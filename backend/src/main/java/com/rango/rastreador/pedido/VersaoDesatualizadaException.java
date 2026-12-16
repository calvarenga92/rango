package com.rango.rastreador.pedido;

/** O If-Match trouxe uma versao antiga: o pedido mudou depois que a pessoa abriu a tela. */
public class VersaoDesatualizadaException extends RuntimeException {

    public VersaoDesatualizadaException(Long id) {
        super("O pedido %d mudou depois da sua leitura. Carregue de novo antes de alterar.".formatted(id));
    }
}
