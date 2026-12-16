package com.rango.rastreador.metricas;

import com.rango.rastreador.eventos.EventoOutboxRepository;
import com.rango.rastreador.metricas.ContadorRequisicoes.Contagem;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * A cada minuto olha os ultimos 5 e avisa quando algo passa do limite: erro 5xx, lentidao ou evento
 * parado na outbox. Avisa UMA vez ao comecar e uma ao normalizar: alerta que repete todo minuto vira
 * ruido e ninguem le. Com pouco movimento nao julga (1 erro em 2 chamadas nao e "50% de erro").
 */
@Component
public class Alerta {

    private static final Logger log = LoggerFactory.getLogger(Alerta.class);
    private static final int JANELA_MINUTOS = 5;

    private final ContadorRequisicoes contador;
    private final EventoOutboxRepository outbox;
    private final AvisoExterno aviso;
    private final double erroMax;
    private final double lentasMax;
    private final long minimo;
    private final boolean filaLigada;

    private final Deque<Contagem> fotos = new ArrayDeque<>();
    private volatile Map<String, String> ativos = Map.of();

    public Alerta(ContadorRequisicoes contador, EventoOutboxRepository outbox, AvisoExterno aviso,
                  @Value("${app.alerta.erro-max:0.01}") double erroMax,
                  @Value("${app.alerta.lentas-max:0.05}") double lentasMax,
                  @Value("${app.alerta.minimo-requisicoes:20}") long minimo,
                  @Value("${app.fila.url:}") String filaUrl) {
        this.contador = contador;
        this.outbox = outbox;
        this.aviso = aviso;
        this.erroMax = erroMax;
        this.lentasMax = lentasMax;
        this.minimo = minimo;
        this.filaLigada = !filaUrl.isBlank();
        fotos.add(contador.agora());
    }

    @Scheduled(fixedRateString = "${app.alerta.intervalo-ms:60000}", initialDelayString = "${app.alerta.intervalo-ms:60000}")
    void avaliar() {
        Contagem agora = contador.agora();
        Contagem janela = agora.menos(fotos.peekFirst());
        fotos.addLast(agora);
        if (fotos.size() > JANELA_MINUTOS) {
            fotos.removeFirst();
        }

        Map<String, String> novos = new TreeMap<>();
        if (janela.total() >= minimo) {
            double erro = (double) janela.erros() / janela.total();
            double lentas = (double) janela.lentas() / janela.total();
            if (erro > erroMax) {
                novos.put("erros", "%.1f%% de erro 5xx em %d requisições".formatted(erro * 100, janela.total()));
            }
            if (lentas > lentasMax) {
                novos.put("lentidao", "%.1f%% das %d requisições acima da meta de tempo"
                        .formatted(lentas * 100, janela.total()));
            }
        }
        if (filaLigada && outbox.existsByPublicadoEmIsNullAndCriadoEmBefore(
                Instant.now().minus(Duration.ofMinutes(JANELA_MINUTOS)))) {
            novos.put("fila", "evento parado há mais de %d minutos sem ir para a fila".formatted(JANELA_MINUTOS));
        }

        Map<String, String> antes = ativos;
        ativos = novos;
        novos.forEach((nome, texto) -> {
            if (!antes.containsKey(nome)) {
                log.error("ALERTA {}: {}", nome, texto);
                aviso.enviar("🔴 Rango: " + texto);
            }
        });
        antes.keySet().stream().filter(nome -> !novos.containsKey(nome)).forEach(nome -> {
            log.info("alerta {} normalizado", nome);
            aviso.enviar("🟢 Rango: " + nome + " normalizou");
        });
    }

    /** So os nomes: a rota de saude e publica e nao precisa contar o volume de acessos. */
    public List<String> ativos() {
        return List.copyOf(ativos.keySet());
    }
}
