package com.rango.rastreador.pedido;

/** Pedido lido e de onde ele veio (vai no cabecalho X-Cache da resposta). */
public record LeituraPedido(PedidoResponse pedido, Origem origem) {

    public enum Origem { HIT, MISS, BYPASS }
}
