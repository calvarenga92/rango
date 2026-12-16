package com.rango.rastreador.eventos;

import com.rango.rastreador.comum.Erros;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Pedidos")
@RestController
class NotificacaoController {

    private final NotificacaoService notificacoes;

    NotificacaoController(NotificacaoService notificacoes) {
        this.notificacoes = notificacoes;
    }

    /** Avisos do pedido. Chegam pela fila, entao aparecem um instante depois da mudanca de status. */
    @Operation(summary = "Lista os avisos do pedido, criados pelo consumidor da fila")
    @Erros(400)
    @GetMapping("/api/pedidos/{id}/notificacoes")
    List<NotificacaoResponse> doPedido(@PathVariable Long id) {
        return notificacoes.doPedido(id);
    }
}
