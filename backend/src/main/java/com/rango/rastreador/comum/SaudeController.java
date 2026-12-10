package com.rango.rastreador.comum;

import com.rango.rastreador.pedido.PedidoCache;
import com.rango.rastreador.redis.RedisSeguro;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Verificacao de saude para a plataforma de hospedagem: responde 200 sem
 * autenticacao e sem tocar no banco nem no Redis, so para dizer que a aplicacao subiu.
 * O estado do Redis vem do disjuntor (sem chamada de rede) e o cache mostra acertos e faltas.
 */
@RestController
class SaudeController {

    private final RedisSeguro redis;
    private final PedidoCache cache;

    SaudeController(RedisSeguro redis, PedidoCache cache) {
        this.redis = redis;
        this.cache = cache;
    }

    @GetMapping("/api/saude")
    Map<String, Object> saude() {
        return Map.of(
                "status", "ok",
                "redis", redis.estado(),
                "cachePedidos", Map.of("acertos", cache.acertos(), "faltas", cache.faltas()));
    }
}
