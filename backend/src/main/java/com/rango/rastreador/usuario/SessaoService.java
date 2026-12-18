package com.rango.rastreador.usuario;

import com.rango.rastreador.seguranca.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * O token de acesso (JWT) vale poucos minutos e nao pode ser cancelado. O refresh token vale dias, mora no
 * banco e serve so para pedir outro par. Cada um vale uma vez: se um ja trocado reaparece, alguem copiou o
 * token, e como nao da para saber quem e o dono, a sessao inteira cai.
 */
@Service
public class SessaoService {

    private static final Logger log = LoggerFactory.getLogger(SessaoService.class);
    private static final SecureRandom ALEATORIO = new SecureRandom();

    private final RefreshTokenRepository tokens;
    private final JwtService jwtService;
    private final Duration validade;
    private final Duration tolerancia;

    public SessaoService(RefreshTokenRepository tokens, JwtService jwtService,
                         @Value("${app.refresh.expiracao-dias:7}") long dias,
                         @Value("${app.refresh.tolerancia-segundos:10}") long toleranciaSegundos) {
        this.tokens = tokens;
        this.jwtService = jwtService;
        this.validade = Duration.ofDays(dias);
        this.tolerancia = Duration.ofSeconds(toleranciaSegundos);
    }

    /** Login novo = familia nova. Entra na transacao de quem chamou. */
    @Transactional(propagation = Propagation.MANDATORY)
    public TokenResponse abrir(Usuario usuario) {
        Instant agora = Instant.now();
        tokens.apagarVencidos(agora);
        return emitir(usuario, UUID.randomUUID().toString(), agora.plus(validade), agora);
    }

    /** noRollbackFor: a recusa por reuso precisa gravar a queda da sessao, e nao desfaze-la. */
    @Retryable(retryFor = ConcurrencyFailureException.class, maxAttempts = 8,
            backoff = @Backoff(delay = 20, maxDelay = 300, multiplier = 2, random = true))
    @Transactional(noRollbackFor = SessaoExpiradaException.class)
    public TokenResponse renovar(String refreshToken) {
        Instant agora = Instant.now();
        RefreshToken atual = tokens.buscarPorHash(hash(refreshToken))
                .filter(t -> t.getExpiraEm().isAfter(agora))
                .orElseThrow(SessaoExpiradaException::new);

        // Trocado ha poucos segundos: duas abas juntas, ou a resposta que se perdeu na rede. Nao e roubo.
        boolean reuso = atual.getUsadoEm() != null && atual.getUsadoEm().plus(tolerancia).isBefore(agora);
        if (reuso) {
            tokens.apagarFamilia(atual.getFamilia());
            log.warn("refresh token reusado: sessao encerrada (usuario {})", atual.getUsuario().getId());
            throw new SessaoExpiradaException();
        }
        tokens.marcarUsado(atual.getId(), agora);
        return emitir(atual.getUsuario(), atual.getFamilia(), atual.getExpiraEm(), agora);
    }

    /** Token desconhecido tambem responde ok: sair duas vezes nao e erro. */
    @Retryable(retryFor = ConcurrencyFailureException.class, maxAttempts = 8,
            backoff = @Backoff(delay = 20, maxDelay = 300, multiplier = 2, random = true))
    @Transactional
    public void encerrar(String refreshToken) {
        tokens.buscarPorHash(hash(refreshToken)).ifPresent(t -> tokens.apagarFamilia(t.getFamilia()));
    }

    private TokenResponse emitir(Usuario usuario, String familia, Instant fimDaSessao, Instant agora) {
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new RefreshToken(usuario, familia, hash(refresh), fimDaSessao));
        return new TokenResponse(jwtService.gerarToken(usuario.getEmail()), "Bearer", jwtService.getValidadeEmSegundos(),
                refresh, Duration.between(agora, fimDaSessao).toSeconds());
    }

    /** SHA-256 basta: o token tem 256 bits aleatorios. O bcrypt existe para senha, que da para adivinhar. */
    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
