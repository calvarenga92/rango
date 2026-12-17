package com.rango.rastreador.eventos;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.comum.RastreioFilter;
import com.rango.rastreador.pedido.StatusPedido;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Grava o evento junto com o pedido. Publicar direto na fila dentro da transacao deixaria duas
 * brechas: a fila recebe e o banco desfaz, ou o banco grava e a fila falha. Aqui ou entram os dois
 * ou nao entra nenhum; quem fala com a fila e o {@link PublicadorOutbox}, depois.
 */
@Service
public class Outbox {

    private final EventoOutboxRepository repositorio;
    private final ObjectMapper json;
    private final boolean ligada;

    public Outbox(EventoOutboxRepository repositorio, ObjectMapper json, @Value("${app.fila.url:}") String url) {
        this.repositorio = repositorio;
        this.json = json;
        this.ligada = !url.isBlank();
    }

    /** MANDATORY: chamar sem transacao aberta e erro de programacao, entao falha na hora. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(Long pedidoId, StatusPedido status) {
        if (!ligada) {
            return; // sem fila configurada ninguem publicaria: a tabela so cresceria
        }
        EventoPedido evento = new EventoPedido(UUID.randomUUID().toString(), pedidoId, status, Instant.now(),
                MDC.get(RastreioFilter.RASTREIO));
        try {
            repositorio.save(new EventoOutbox(evento.eventoId(), json.writeValueAsString(evento), evento.ocorridoEm()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("evento do pedido nao virou JSON", e);
        }
    }
}
