package com.rango.rastreador.eventos;

import java.time.Instant;

public record NotificacaoResponse(String mensagem, Instant criadaEm) {
}
