package com.rango.rastreador.seguranca;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.comum.ApiError;
import com.rango.rastreador.redis.RedisSeguro;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite de requisicoes por janela fixa de 1 minuto, contado no Redis (vale para todas as
 * instancias da API, o que um contador em memoria nao faria).
 *
 * <ul>
 *   <li>Logado: conta por usuario (o e-mail do token). Trocar de IP nao fura o limite.</li>
 *   <li>Anonimo (login e cadastro): conta por IP, com limite menor. Protege a senha de forca bruta.</li>
 * </ul>
 *
 * INCR + PEXPIRE rodam juntos num script Lua: atomico, sem chave que nasce sem prazo.
 * Redis fora: a requisicao passa (melhor atender sem limite do que derrubar todo mundo).
 *
 * Nao e @Component de proposito: entra so na cadeia do Spring Security, depois do JWT,
 * para ja saber quem e o usuario.
 */
public class LimiteRequisicoesFilter extends OncePerRequestFilter {

    private static final DefaultRedisScript<List> CONTAR = new DefaultRedisScript<>("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return {n, redis.call('PTTL', KEYS[1])}
            """, List.class);

    private static final long JANELA_MS = 60_000;

    private final RedisSeguro redis;
    private final ObjectMapper json;
    private final int limiteAutenticado;
    private final int limiteAnonimo;

    public LimiteRequisicoesFilter(RedisSeguro redis, ObjectMapper json, int limiteAutenticado, int limiteAnonimo) {
        this.redis = redis;
        this.json = json;
        this.limiteAutenticado = limiteAutenticado;
        this.limiteAnonimo = limiteAnonimo;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String rota = request.getRequestURI();
        return "OPTIONS".equalsIgnoreCase(request.getMethod()) || "/api/saude".equals(rota)
                // a tela da documentacao baixa varios arquivos e gastaria o limite de quem ainda vai fazer login
                || rota.startsWith("/swagger-ui") || rota.startsWith("/v3/api-docs");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean logado = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
        String chave = logado ? "limite:u:" + auth.getName() : "limite:ip:" + ipDoCliente(request);
        int limite = logado ? limiteAutenticado : limiteAnonimo;

        Optional<List> contagem = redis.tentar("limite",
                r -> r.execute(CONTAR, List.of(chave), String.valueOf(JANELA_MS)));
        if (contagem.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }

        long usadas = ((Number) contagem.get().get(0)).longValue();
        long restanteMs = Math.max(((Number) contagem.get().get(1)).longValue(), 0);
        response.setHeader("X-RateLimit-Limit", String.valueOf(limite));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(Math.max(limite - usadas, 0)));

        if (usadas > limite) {
            long segundos = Math.max((restanteMs + 999) / 1000, 1);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(segundos));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            json.writeValue(response.getWriter(), ApiError.de("LIMITE_REQUISICOES",
                    "Muitas requisições em pouco tempo. Tente de novo em %d s.".formatted(segundos)));
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * No Render a API fica atras de um proxy que ACRESCENTA o IP real no fim do X-Forwarded-For.
     * O inicio do cabecalho vem do cliente e pode ser forjado; por isso vale o ultimo valor.
     */
    static String ipDoCliente(HttpServletRequest request) {
        String encaminhado = request.getHeader("X-Forwarded-For");
        if (encaminhado != null && !encaminhado.isBlank()) {
            String[] ips = encaminhado.split(",");
            return ips[ips.length - 1].trim();
        }
        return request.getRemoteAddr();
    }
}
