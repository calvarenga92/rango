package com.rango.rastreador.eventos;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.comum.RastreioFilter;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

/** Ouve a fila e entrega ao service. Excecao aqui = nova tentativa e, na terceira, fila de falhas. */
public class ConsumidorNotificacoes {

    private static final Logger log = LoggerFactory.getLogger(ConsumidorNotificacoes.class);

    private final NotificacaoService notificacoes;
    private final ObjectMapper json;

    public ConsumidorNotificacoes(NotificacaoService notificacoes, ObjectMapper json) {
        this.notificacoes = notificacoes;
        this.json = json;
    }

    @RabbitListener(queues = FilaConfig.FILA)
    public void receber(Message mensagem) throws IOException {
        EventoPedido evento = json.readValue(mensagem.getBody(), EventoPedido.class);
        // outra thread, segundos depois: o codigo da requisicao veio dentro do evento
        MDC.put(RastreioFilter.RASTREIO, evento.rastreio());
        try {
            notificacoes.registrar(evento);
            log.info("aviso do pedido {} processado: {}", evento.pedidoId(), evento.status());
        } catch (RuntimeException e) {
            // quem desiste e manda para a fila de falhas nao conhece o codigo: registra aqui
            log.warn("aviso do pedido {} falhou: {}", evento.pedidoId(), e.toString());
            throw e;
        } finally {
            MDC.remove(RastreioFilter.RASTREIO);
        }
    }
}
