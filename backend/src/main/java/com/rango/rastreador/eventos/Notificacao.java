package com.rango.rastreador.eventos;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Aviso ao cliente sobre o pedido, criado por quem consome a fila. */
@Entity
@Table(name = "notificacao")
public class Notificacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Unico: o mesmo evento entregue duas vezes nao vira dois avisos, nem com dois consumidores. */
    @Column(name = "evento_id", nullable = false, unique = true, length = 36)
    private String eventoId;

    @Column(name = "pedido_id", nullable = false)
    private Long pedidoId;

    @Column(nullable = false)
    private String mensagem;

    @Column(name = "criada_em", nullable = false)
    private Instant criadaEm;

    protected Notificacao() {
    }

    public Notificacao(String eventoId, Long pedidoId, String mensagem, Instant criadaEm) {
        this.eventoId = eventoId;
        this.pedidoId = pedidoId;
        this.mensagem = mensagem;
        this.criadaEm = criadaEm;
    }

    public String getMensagem() {
        return mensagem;
    }

    public Instant getCriadaEm() {
        return criadaEm;
    }
}
