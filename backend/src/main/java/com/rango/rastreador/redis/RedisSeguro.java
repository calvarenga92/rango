package com.rango.rastreador.redis;

import java.time.Clock;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Porta unica para o Redis. O Redis aqui e acelerador e protecao, nao fonte da verdade
 * (o pedido mora no banco), entao a regra e: Redis fora nao derruba a API.
 *
 * <ul>
 *   <li>{@link #tentar}: quem pode seguir sem Redis (cache, limite, idempotencia) recebe vazio.</li>
 *   <li>{@link #exigir}: quem nao tem resposta honesta sem Redis (reserva) recebe 503.</li>
 * </ul>
 *
 * Depois de uma falha o Redis fica "fora" por alguns segundos (um disjuntor simples):
 * sem isso, cada requisicao pagaria o timeout inteiro enquanto ele estiver caido.
 *
 * <p>Ao subir, a conexao e aquecida em segundo plano com algumas tentativas: no plano gratuito
 * a primeira conexao depois do boot falhava, e a primeira pessoa a abrir o app pegava 30 s sem Redis.
 */
@Component
public class RedisSeguro {

    private static final Logger log = LoggerFactory.getLogger(RedisSeguro.class);
    private static final int TENTATIVAS_AO_SUBIR = 6;

    private final StringRedisTemplate redis;
    private final long pausaMs;
    private final Clock relogio;
    private volatile long foraAte;

    @Autowired
    public RedisSeguro(ObjectProvider<RedisConnectionFactory> conexao,
                       @Value("${app.redis.pausa-apos-falha-segundos:30}") long pausaSegundos) {
        this(conexao.getIfAvailable(), pausaSegundos, Clock.systemUTC());
    }

    RedisSeguro(RedisConnectionFactory conexao, long pausaSegundos, Clock relogio) {
        this.redis = conexao == null ? null : new StringRedisTemplate(conexao);
        this.pausaMs = pausaSegundos * 1000;
        this.relogio = relogio;
    }

    /** Executa no Redis; se ele nao estiver configurado ou falhar, devolve vazio e a API segue. */
    /**
     * Abre a conexao antes de alguem precisar dela. Falha aqui nao abre o disjuntor (ninguem esta
     * esperando); quando o PING responde, fecha o disjuntor se uma requisicao o abriu nesse meio-tempo.
     */
    @EventListener(ApplicationReadyEvent.class)
    void aquecer() {
        if (redis == null) {
            return;
        }
        Thread.ofVirtual().name("redis-aquecer").start(() -> {
            for (int tentativa = 1; tentativa <= TENTATIVAS_AO_SUBIR; tentativa++) {
                try {
                    redis.execute((RedisCallback<String>) c -> c.ping());
                    foraAte = 0;
                    log.info("Redis pronto (tentativa {} de {})", tentativa, TENTATIVAS_AO_SUBIR);
                    return;
                } catch (RuntimeException e) {
                    log.info("Redis ainda nao respondeu (tentativa {} de {}): {}", tentativa, TENTATIVAS_AO_SUBIR, causa(e));
                    dormir(1000L * tentativa);
                }
            }
            log.warn("Redis nao respondeu ao subir; a API segue e cada uso tenta de novo sozinho");
        });
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String causa(RuntimeException e) {
        Throwable raiz = NestedExceptionUtils.getMostSpecificCause(e);
        return raiz.getClass().getSimpleName() + ": " + raiz.getMessage();
    }

    public <T> Optional<T> tentar(String operacao, Function<StringRedisTemplate, T> comando) {
        if (!disponivel()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(comando.apply(redis));
        } catch (RuntimeException e) {
            foraAte = relogio.millis() + pausaMs;
            log.warn("Redis falhou em '{}' ({}); seguindo sem ele por {} s", operacao, causa(e), pausaMs / 1000);
            return Optional.empty();
        }
    }

    /** Executa no Redis; se ele nao estiver disponivel, lanca {@link RedisIndisponivelException} (503). */
    public <T> T exigir(String operacao, Function<StringRedisTemplate, T> comando) {
        if (!disponivel()) {
            throw new RedisIndisponivelException();
        }
        try {
            return comando.apply(redis);
        } catch (RuntimeException e) {
            foraAte = relogio.millis() + pausaMs;
            log.warn("Redis falhou em '{}' ({}); recurso indisponivel por {} s", operacao, causa(e), pausaMs / 1000);
            throw new RedisIndisponivelException();
        }
    }

    public boolean disponivel() {
        return redis != null && relogio.millis() >= foraAte;
    }

    /** Para a saude: "desligado" (sem REDIS_URL), "fora" (falhou ha pouco) ou "ok". Nao faz chamada de rede. */
    public String estado() {
        if (redis == null) {
            return "desligado";
        }
        return disponivel() ? "ok" : "fora";
    }
}
