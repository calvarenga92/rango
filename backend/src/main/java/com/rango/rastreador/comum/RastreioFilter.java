package com.rango.rastreador.comum;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Da um codigo a cada requisicao e o coloca no MDC: toda linha de log escrita no caminho sai com ele
 * (ver logging.pattern.correlation). Vem antes da seguranca, entao 401 e 429 tambem tem codigo.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RastreioFilter extends OncePerRequestFilter {

    public static final String CABECALHO = "X-Request-Id";
    /** Nome do codigo no MDC, no corpo do erro e no evento da fila. */
    public static final String RASTREIO = "rastreio";

    private static final Logger log = LoggerFactory.getLogger(RastreioFilter.class);
    /** O valor vem de fora e vai para o log: sem espaco nem quebra de linha, ninguem forja uma linha. */
    private static final Pattern ACEITO = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String rastreio = codigo(request.getHeader(CABECALHO));
        response.setHeader(CABECALHO, rastreio);
        MDC.put(RASTREIO, rastreio);
        long inicio = System.nanoTime();
        boolean estourou = true;
        try {
            chain.doFilter(request, response);
            estourou = false;
        } finally {
            if (!chamadaDeRobo(request)) {
                // so o caminho: a query pode ter dado de quem chamou
                log.info("{} {} {} em {} ms", request.getMethod(), request.getRequestURI(),
                        estourou ? 500 : response.getStatus(), (System.nanoTime() - inicio) / 1_000_000);
            }
            MDC.remove(RASTREIO); // a thread volta para o pool e atende outra pessoa
        }
    }

    /** Saude e metricas sao chamadas o tempo todo e so fariam barulho no log e no alerta. */
    public static boolean chamadaDeRobo(HttpServletRequest request) {
        String caminho = request.getRequestURI();
        return "/api/saude".equals(caminho) || caminho.startsWith("/actuator");
    }

    private static String codigo(String recebido) {
        return recebido != null && ACEITO.matcher(recebido).matches()
                ? recebido
                : UUID.randomUUID().toString().replace("-", "").substring(0, 12); // curto para ditar ao suporte
    }
}
