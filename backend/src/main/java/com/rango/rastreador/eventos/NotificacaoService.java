package com.rango.rastreador.eventos;

import com.rango.rastreador.pedido.StatusPedido;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificacaoService {

    private final NotificacaoRepository repositorio;

    public NotificacaoService(NotificacaoRepository repositorio) {
        this.repositorio = repositorio;
    }

    /**
     * A fila entrega pelo menos uma vez, entao repetido e normal e nao e erro. Se dois consumidores
     * passarem juntos pela verificacao, a chave unica barra o segundo e a nova tentativa ja acha o aviso.
     */
    @Transactional
    public void registrar(EventoPedido evento) {
        if (repositorio.existsByEventoId(evento.eventoId())) {
            return;
        }
        repositorio.save(new Notificacao(
                evento.eventoId(), evento.pedidoId(), mensagem(evento.status()), Instant.now()));
    }

    @Transactional(readOnly = true)
    public List<NotificacaoResponse> doPedido(Long pedidoId) {
        return repositorio.findByPedidoIdOrderByIdAsc(pedidoId).stream()
                .map(n -> new NotificacaoResponse(n.getMensagem(), n.getCriadaEm()))
                .toList();
    }

    private static String mensagem(StatusPedido status) {
        return switch (status) {
            case RECEBIDO -> "Recebemos o seu pedido.";
            case EM_PREPARO -> "Seu pedido está em preparo.";
            case SAIU_PARA_ENTREGA -> "Seu pedido saiu para entrega.";
            case ENTREGUE -> "Seu pedido foi entregue.";
            case CANCELADO -> "Seu pedido foi cancelado.";
        };
    }
}
