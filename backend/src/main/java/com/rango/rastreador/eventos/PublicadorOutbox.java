package com.rango.rastreador.eventos;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Le os eventos pendentes e publica, na ordem em que nasceram. So marca como publicado depois que o
 * RabbitMQ CONFIRMA; falhou, para a rodada e tenta de novo na proxima. Cair entre confirmar e marcar
 * publica o mesmo evento duas vezes (pelo menos uma vez): por isso o consumidor ignora repetido.
 * Nenhuma transacao do banco fica aberta enquanto espera a rede.
 */
public class PublicadorOutbox {

    private static final Logger log = LoggerFactory.getLogger(PublicadorOutbox.class);
    private static final long ESPERA_CONFIRMACAO_MS = 5000;

    private final EventoOutboxRepository repositorio;
    private final RabbitTemplate rabbit;
    private volatile boolean fora;

    public PublicadorOutbox(EventoOutboxRepository repositorio, RabbitTemplate rabbit) {
        this.repositorio = repositorio;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelayString = "${app.fila.intervalo-ms:2000}")
    public void publicarPendentes() {
        for (EventoOutbox evento : repositorio.findTop20ByPublicadoEmIsNullOrderByIdAsc()) {
            try {
                publicar(evento);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                if (!fora) { // uma linha por queda, nao uma a cada rodada
                    log.warn("fila fora, eventos ficam guardados no banco: {}", e.toString());
                }
                fora = true;
                return;
            }
            repositorio.marcarPublicado(evento.getId(), Instant.now());
            if (fora) {
                log.info("fila voltou, publicando os eventos guardados");
                fora = false;
            }
        }
    }

    private void publicar(EventoOutbox evento) throws Exception {
        Message mensagem = MessageBuilder.withBody(evento.getConteudo().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(evento.getEventoId())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        CorrelationData confirmacao = new CorrelationData(evento.getEventoId());
        rabbit.send(FilaConfig.EXCHANGE, FilaConfig.ROTA_STATUS, mensagem, confirmacao);

        CorrelationData.Confirm resposta =
                confirmacao.getFuture().get(ESPERA_CONFIRMACAO_MS, TimeUnit.MILLISECONDS);
        if (!resposta.isAck()) {
            throw new IllegalStateException("RabbitMQ recusou a mensagem: " + resposta.getReason());
        }
        if (confirmacao.getReturned() != null) { // confirmou, mas nenhuma fila recebeu
            throw new IllegalStateException("mensagem sem fila de destino");
        }
    }

    public boolean fora() {
        return fora;
    }
}
