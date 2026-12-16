package com.rango.rastreador.eventos;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NotificacaoController {

    private final NotificacaoService notificacoes;

    NotificacaoController(NotificacaoService notificacoes) {
        this.notificacoes = notificacoes;
    }

    /** Avisos do pedido. Chegam pela fila, entao aparecem um instante depois da mudanca de status. */
    @GetMapping("/api/pedidos/{id}/notificacoes")
    List<NotificacaoResponse> doPedido(@PathVariable Long id) {
        return notificacoes.doPedido(id);
    }
}
