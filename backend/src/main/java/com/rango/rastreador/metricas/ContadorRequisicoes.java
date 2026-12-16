package com.rango.rastreador.metricas;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Conta, por fora de todos os outros filtros, quantas requisicoes houve, quantas deram 5xx e quantas
 * passaram da meta de tempo. O alerta vive disso: "mais de 5% acima da meta" e o mesmo que
 * "p95 acima da meta", sem guardar a duracao de cada uma.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ContadorRequisicoes extends OncePerRequestFilter {

    public record Contagem(long total, long erros, long lentas) {

        Contagem menos(Contagem antes) {
            return new Contagem(total - antes.total, erros - antes.erros, lentas - antes.lentas);
        }
    }

    private final LongAdder total = new LongAdder();
    private final LongAdder erros = new LongAdder();
    private final LongAdder lentas = new LongAdder();
    private final long metaMs;

    public ContadorRequisicoes(@Value("${app.alerta.meta-ms:500}") long metaMs) {
        this.metaMs = metaMs;
    }

    /** Saude e metricas sao chamadas por robo o tempo todo: entrariam como sucesso e esconderiam o erro. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String caminho = request.getRequestURI();
        return "/api/saude".equals(caminho) || caminho.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long inicio = System.nanoTime();
        boolean estourou = true;
        try {
            chain.doFilter(request, response);
            estourou = false;
        } finally {
            registrar(estourou || response.getStatus() >= 500, (System.nanoTime() - inicio) / 1_000_000);
        }
    }

    void registrar(boolean erro, long duracaoMs) {
        total.increment();
        if (erro) {
            erros.increment();
        }
        if (duracaoMs > metaMs) {
            lentas.increment();
        }
    }

    public Contagem agora() {
        return new Contagem(total.sum(), erros.sum(), lentas.sum());
    }
}
