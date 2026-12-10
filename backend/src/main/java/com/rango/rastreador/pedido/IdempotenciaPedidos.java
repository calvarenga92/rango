package com.rango.rastreador.pedido;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.redis.RedisSeguro;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Criacao de pedido idempotente pelo cabecalho {@code Idempotency-Key}: se o app reenviar
 * (timeout, rede caiu, clique duplo), o segundo envio devolve o MESMO pedido em vez de criar outro.
 *
 * <p>Chave no Redis: {@code idem:<usuario>:<chave>} → {@code <hash do corpo>|<id do pedido>}.
 * <ol>
 *   <li>SET NX com prazo curto marca "em andamento" (so um envio passa).</li>
 *   <li>Pedido criado: grava o id e estica o prazo para 24 h.</li>
 *   <li>Falhou: apaga a chave, o cliente pode tentar de novo.</li>
 * </ol>
 * Mesma chave com corpo diferente → 422: o cliente errou, nao e repeticao.
 * Redis fora: cria normalmente (pode duplicar num reenvio; troca consciente — perder a venda e pior).
 */
@Component
public class IdempotenciaPedidos {

    private static final Pattern FORMATO = Pattern.compile("[A-Za-z0-9_-]{1,100}");

    private final RedisSeguro redis;
    private final ObjectMapper json;
    private final Duration ttl;
    private final Duration emAndamento;

    public IdempotenciaPedidos(RedisSeguro redis, ObjectMapper json,
                               @Value("${app.idempotencia.ttl-horas:24}") long ttlHoras,
                               @Value("${app.idempotencia.em-andamento-segundos:30}") long emAndamentoSegundos) {
        this.redis = redis;
        this.json = json;
        this.ttl = Duration.ofHours(ttlHoras);
        this.emAndamento = Duration.ofSeconds(emAndamentoSegundos);
    }

    public record Resultado(PedidoResponse pedido, boolean repetido) {
    }

    public Resultado criar(String usuario, String chave, CriarPedidoRequest pedido,
                           Supplier<PedidoResponse> criar, java.util.function.Function<Long, PedidoResponse> buscar) {
        if (chave == null) {
            return new Resultado(criar.get(), false);
        }
        if (!FORMATO.matcher(chave).matches()) {
            throw new ChaveIdempotenciaInvalidaException();
        }

        String redisChave = "idem:" + usuario + ":" + chave;
        String hash = hash(pedido);

        Optional<Boolean> primeiro = redis.tentar("idempotencia:marcar",
                r -> r.opsForValue().setIfAbsent(redisChave, hash + "|", emAndamento));
        if (primeiro.isEmpty()) {
            return new Resultado(criar.get(), false); // Redis fora: segue sem idempotencia
        }

        if (primeiro.get()) {
            PedidoResponse criado;
            try {
                criado = criar.get();
            } catch (RuntimeException e) {
                redis.tentar("idempotencia:desfazer", r -> r.delete(redisChave));
                throw e;
            }
            redis.tentar("idempotencia:concluir", r -> {
                r.opsForValue().set(redisChave, hash + "|" + criado.id(), ttl);
                return null;
            });
            return new Resultado(criado, false);
        }

        String salvo = redis.tentar("idempotencia:ler", r -> r.opsForValue().get(redisChave)).orElse(null);
        if (salvo == null) {
            // expirou entre o SET NX e o GET (raro): trata como envio novo
            return criar(usuario, chave, pedido, criar, buscar);
        }
        String[] partes = salvo.split("\\|", 2);
        if (!partes[0].equals(hash)) {
            throw new ChaveIdempotenciaReutilizadaException();
        }
        if (partes.length < 2 || partes[1].isEmpty()) {
            throw new RequisicaoEmAndamentoException();
        }
        return new Resultado(buscar.apply(Long.valueOf(partes[1])), true);
    }

    private String hash(CriarPedidoRequest pedido) {
        try {
            byte[] corpo = json.writeValueAsString(pedido).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(corpo));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Nao foi possivel calcular o hash do pedido", e);
        }
    }
}
