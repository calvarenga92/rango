package com.rango.rastreador.metricas;

import com.rango.rastreador.eventos.EventoOutboxRepository;
import com.rango.rastreador.pedido.PedidoCache;
import com.rango.rastreador.redis.RedisSeguro;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Metricas do negocio, ao lado das que o Spring ja mede (HTTP, JVM e conexoes do banco). */
@Configuration
@EnableScheduling
public class MetricasConfig {

    @Bean
    MeterBinder metricasDoRango(EventoOutboxRepository outbox, PedidoCache cache, RedisSeguro redis) {
        return registro -> {
            Gauge.builder("rango.outbox.pendentes", outbox, EventoOutboxRepository::countByPublicadoEmIsNull)
                    .description("eventos gravados e ainda nao confirmados pela fila").register(registro);
            Gauge.builder("rango.redis.disponivel", redis, r -> r.disponivel() ? 1 : 0)
                    .description("1 = em uso, 0 = fora ou desligado").register(registro);
            FunctionCounter.builder("rango.cache.pedidos", cache, PedidoCache::acertos)
                    .tag("resultado", "acerto").register(registro);
            FunctionCounter.builder("rango.cache.pedidos", cache, PedidoCache::faltas)
                    .tag("resultado", "falta").register(registro);
        };
    }
}
