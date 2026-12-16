package com.rango.rastreador.eventos;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Evento gravado na MESMA transacao do pedido, esperando ser publicado na fila. */
@Entity
@Table(name = "evento_outbox")
public class EventoOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identidade do evento: vai na mensagem e e o que o consumidor usa para ignorar repetido. */
    @Column(name = "evento_id", nullable = false, unique = true, length = 36)
    private String eventoId;

    @Column(nullable = false, length = 1000)
    private String conteudo;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    /** Nulo = ainda nao confirmado pela fila. */
    @Column(name = "publicado_em")
    private Instant publicadoEm;

    protected EventoOutbox() {
    }

    public EventoOutbox(String eventoId, String conteudo, Instant criadoEm) {
        this.eventoId = eventoId;
        this.conteudo = conteudo;
        this.criadoEm = criadoEm;
    }

    public Long getId() {
        return id;
    }

    public String getEventoId() {
        return eventoId;
    }

    public String getConteudo() {
        return conteudo;
    }
}
