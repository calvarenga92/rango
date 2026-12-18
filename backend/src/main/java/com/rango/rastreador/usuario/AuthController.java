package com.rango.rastreador.usuario;

import com.rango.rastreador.comum.Erros;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Conta")
@SecurityRequirements
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SessaoService sessoes;

    public AuthController(AuthService authService, SessaoService sessoes) {
        this.authService = authService;
        this.sessoes = sessoes;
    }

    @Operation(summary = "Cria a conta e devolve o token")
    @Erros({400, 409})
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping("/cadastro")
    public ResponseEntity<TokenResponse> cadastrar(@Valid @RequestBody CadastroRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.cadastrar(request));
    }

    @Operation(summary = "Entra e devolve o token")
    @Erros({400, 401})
    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.autenticar(request));
    }

    @Operation(summary = "Troca o refresh token por um par novo", description = "Cada refresh token vale uma vez. "
            + "Reusar um que já foi trocado encerra a sessão inteira (401 SESSAO_EXPIRADA).")
    @Erros({400, 401})
    @PostMapping("/renovar")
    public TokenResponse renovar(@Valid @RequestBody RefreshTokenRequest request) {
        return sessoes.renovar(request.refreshToken());
    }

    @Operation(summary = "Encerra a sessão", description = "Nenhum refresh token deste login volta a valer. "
            + "O token de acesso já emitido vale até vencer.")
    @Erros({400})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PostMapping("/sair")
    public void sair(@Valid @RequestBody RefreshTokenRequest request) {
        sessoes.encerrar(request.refreshToken());
    }
}
