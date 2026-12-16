package com.rango.rastreador.pedido;

import java.util.List;

/** Uma pagina da listagem. O total e a proxima pagina vao em cabecalho, e o corpo continua uma lista. */
public record PaginaPedidos(List<PedidoResponse> pedidos, long total, boolean temProxima) {
}
