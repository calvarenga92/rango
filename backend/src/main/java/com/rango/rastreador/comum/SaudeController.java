package com.rango.rastreador.comum;

import com.rango.rastreador.eventos.PublicadorOutbox;
import com.rango.rastreador.pedido.PedidoCache;
import com.rango.rastreador.redis.RedisSeguro;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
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
    private final PublicadorOutbox publicador;

    SaudeController(RedisSeguro redis, PedidoCache cache, ObjectProvider<PublicadorOutbox> publicador) {
        this.redis = redis;
        this.cache = cache;
        this.publicador = publicador.getIfAvailable();
    }

    @GetMapping("/api/saude")
    Map<String, Object> saude() {
        return Map.of(
                "status", "ok",
                "redis", redis.estado(),
                "fila", publicador == null ? "desligada" : publicador.fora() ? "fora" : "ligada",
                "cachePedidos", Map.of("acertos", cache.acertos(), "faltas", cache.faltas()));
    }
}
