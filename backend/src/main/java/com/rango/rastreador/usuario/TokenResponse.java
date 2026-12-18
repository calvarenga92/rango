package com.rango.rastreador.usuario;

/** refreshExpiraEmSegundos = quanto falta para o fim da sessao; renovar nao aumenta esse prazo. */
public record TokenResponse(String token, String tipo, long expiraEmSegundos,
                            String refreshToken, long refreshExpiraEmSegundos) {
}
