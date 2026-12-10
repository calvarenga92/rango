package com.rango.rastreador.pedido;

import java.time.Instant;

public record ReservaResponse(Long pedidoId, Instant expiraEm) {
}
