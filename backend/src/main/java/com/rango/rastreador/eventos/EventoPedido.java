package com.rango.rastreador.eventos;

import com.rango.rastreador.pedido.StatusPedido;
import java.time.Instant;

/** O que vai na mensagem. So o necessario: nada de nome nem endereco do cliente circulando na fila. */
public record EventoPedido(String eventoId, Long pedidoId, StatusPedido status, Instant ocorridoEm) {
}
