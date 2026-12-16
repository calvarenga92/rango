package com.rango.rastreador.eventos;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

/** Ouve a fila e entrega ao service. Excecao aqui = nova tentativa e, na terceira, fila de falhas. */
public class ConsumidorNotificacoes {

    private final NotificacaoService notificacoes;
    private final ObjectMapper json;

    public ConsumidorNotificacoes(NotificacaoService notificacoes, ObjectMapper json) {
        this.notificacoes = notificacoes;
        this.json = json;
    }

    @RabbitListener(queues = FilaConfig.FILA)
    public void receber(Message mensagem) throws IOException {
        notificacoes.registrar(json.readValue(mensagem.getBody(), EventoPedido.class));
    }
}
