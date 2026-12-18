package com.rango.rastreador.usuario;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessaoService sessoes;

    public AuthService(UsuarioRepository usuarioRepository,
                       PasswordEncoder passwordEncoder,
                       SessaoService sessoes) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessoes = sessoes;
    }

    @Retryable(retryFor = ConcurrencyFailureException.class, maxAttempts = 8,
            backoff = @Backoff(delay = 20, maxDelay = 300, multiplier = 2, random = true))
    @Transactional
    public TokenResponse cadastrar(CadastroRequest request) {
        if (usuarioRepository.existsByEmail(request.email())) {
            throw new EmailJaCadastradoException(request.email());
        }

        Usuario usuario = new Usuario(
                request.nome(),
                request.email(),
                passwordEncoder.encode(request.senha()));

        return sessoes.abrir(usuarioRepository.save(usuario));
    }

    @Retryable(retryFor = ConcurrencyFailureException.class, maxAttempts = 8,
            backoff = @Backoff(delay = 20, maxDelay = 300, multiplier = 2, random = true))
    @Transactional
    public TokenResponse autenticar(LoginRequest request) {
        Usuario usuario = usuarioRepository.findByEmail(request.email())
                .orElseThrow(CredenciaisInvalidasException::new);

        if (!passwordEncoder.matches(request.senha(), usuario.getSenhaHash())) {
            throw new CredenciaisInvalidasException();
        }

        return sessoes.abrir(usuario);
    }
}
