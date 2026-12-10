package com.rango.rastreador.pedido;

/** A mesma Idempotency-Key ainda esta sendo processada (ex.: dois cliques quase juntos). */
public class RequisicaoEmAndamentoException extends RuntimeException {

    public RequisicaoEmAndamentoException() {
        super("Este pedido ainda está sendo criado. Aguarde um instante.");
    }
}
