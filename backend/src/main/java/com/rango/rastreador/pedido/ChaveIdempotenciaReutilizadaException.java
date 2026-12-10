package com.rango.rastreador.pedido;

/** A Idempotency-Key ja foi usada com outro conteudo: e erro do cliente, nao repeticao. */
public class ChaveIdempotenciaReutilizadaException extends RuntimeException {

    public ChaveIdempotenciaReutilizadaException() {
        super("Esta chave de idempotência já foi usada com outro pedido.");
    }
}
