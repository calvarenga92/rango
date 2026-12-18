package com.rango.rastreador.usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token é obrigatório")
        @Size(max = 100, message = "Refresh token inválido")
        String refreshToken) {
}
