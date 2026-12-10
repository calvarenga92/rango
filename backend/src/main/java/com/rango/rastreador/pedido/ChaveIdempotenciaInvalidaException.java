package com.rango.rastreador.pedido;

/** Idempotency-Key fora do formato (1 a 100 caracteres: letras, numeros, - e _). */
public class ChaveIdempotenciaInvalidaException extends RuntimeException {

    public ChaveIdempotenciaInvalidaException() {
        super("Idempotency-Key deve ter de 1 a 100 caracteres: letras, números, - e _");
    }
}
