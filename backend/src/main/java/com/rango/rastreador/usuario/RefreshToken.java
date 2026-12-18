package com.rango.rastreador.usuario;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "refresh_token")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    /** Todos os tokens do mesmo login. */
    @Column(nullable = false, length = 36)
    private String familia;

    /** SHA-256 do token. O token em si so existe na resposta enviada. */
    @Column(nullable = false, unique = true, length = 64)
    private String hash;

    /** O fim da sessao, herdado a cada renovacao: renovar nao estica o prazo do login. */
    @Column(name = "expira_em", nullable = false)
    private Instant expiraEm;

    /** Nulo = ainda vale. Preenchido = ja foi trocado por outro. */
    @Column(name = "usado_em")
    private Instant usadoEm;

    protected RefreshToken() {
    }

    public RefreshToken(Usuario usuario, String familia, String hash, Instant expiraEm) {
        this.usuario = usuario;
        this.familia = familia;
        this.hash = hash;
        this.expiraEm = expiraEm;
    }

    public Long getId() {
        return id;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public String getFamilia() {
        return familia;
    }

    public Instant getExpiraEm() {
        return expiraEm;
    }

    public Instant getUsadoEm() {
        return usadoEm;
    }
}
