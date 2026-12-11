package com.rango.rastreador.pedido;

/** Como esta a reserva agora, lida do Redis: de quem e quanto falta para o TTL apagar a chave. */
public record ReservaEstado(Long pedidoId, boolean reservado, boolean suaReserva, long segundosRestantes) {
}
