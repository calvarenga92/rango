package com.rango.rastreador.pedido;

/** Outra pessoa esta com o pedido reservado: so ela altera ate liberar ou o prazo vencer. */
public class PedidoReservadoException extends RuntimeException {

    public PedidoReservadoException(Long id, long segundosRestantes) {
        super("O pedido %d está reservado por outra pessoa por mais %d s".formatted(id, segundosRestantes));
    }
}
