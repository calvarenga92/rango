package com.rango.rastreador.pedido;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.redis.RedisSeguro;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cache-aside do pedido por id no Redis. O rastreamento e o caminho quente (o cliente
 * fica atualizando a tela do pedido) e o pedido muda pouco: so quando o status anda.
 *
 * <p>Invalidacao: mudou o status, a chave e apagada depois do commit (ver PedidoService).
 * O TTL e a rede de seguranca se alguma invalidacao se perder.
 */
@Component
public class PedidoCache {

    // v2: o pedido ganhou a versao; a chave nova evita ler do cache um JSON antigo, sem ela
    private static final String PREFIXO = "pedido:v2:";

    private final RedisSeguro redis;
    private final ObjectMapper json;
    private final Duration ttl;
    private final AtomicLong acertos = new AtomicLong();
    private final AtomicLong faltas = new AtomicLong();

    public PedidoCache(RedisSeguro redis, ObjectMapper json,
                       @Value("${app.cache.pedido-ttl-segundos:60}") long ttlSegundos) {
        this.redis = redis;
        this.json = json;
        this.ttl = Duration.ofSeconds(ttlSegundos);
    }

    /** O Redis esta de pe agora (sem Redis configurado ou com o disjuntor aberto: nao). */
    boolean disponivel() {
        return redis.disponivel();
    }

    Optional<PedidoResponse> buscar(Long id) {
        if (!redis.disponivel()) {
            return Optional.empty();
        }
        Optional<PedidoResponse> encontrado = redis.tentar("cache:buscar", r -> r.opsForValue().get(PREFIXO + id))
                .flatMap(this::ler);
        (encontrado.isPresent() ? acertos : faltas).incrementAndGet();
        return encontrado;
    }

    void guardar(PedidoResponse pedido) {
        try {
            String valor = json.writeValueAsString(pedido);
            redis.tentar("cache:guardar", r -> {
                r.opsForValue().set(PREFIXO + pedido.id(), valor, ttl);
                return null;
            });
        } catch (JsonProcessingException e) {
            // cache e opcional: sem ele a proxima leitura vai ao banco
        }
    }

    void remover(Long id) {
        redis.tentar("cache:remover", r -> r.delete(PREFIXO + id));
    }

    public long acertos() {
        return acertos.get();
    }

    public long faltas() {
        return faltas.get();
    }

    private Optional<PedidoResponse> ler(String valor) {
        try {
            return Optional.of(json.readValue(valor, PedidoResponse.class));
        } catch (JsonProcessingException e) {
            return Optional.empty(); // formato antigo no cache: trata como falta e regrava
        }
    }
}
