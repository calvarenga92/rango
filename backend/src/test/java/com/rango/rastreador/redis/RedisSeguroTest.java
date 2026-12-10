package com.rango.rastreador.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;

class RedisSeguroTest {

    private static final class RelogioAjustavel extends Clock {
        private Instant agora = Instant.parse("2026-12-10T12:00:00Z");

        void avancar(Duration d) {
            agora = agora.plus(d);
        }

        @Override
        public Instant instant() {
            return agora;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }

    @Test
    @DisplayName("sem REDIS_URL: tentar devolve vazio, exigir responde indisponivel e o estado e 'desligado'")
    void semRedis() {
        RedisSeguro redis = new RedisSeguro(null, 30, Clock.systemUTC());

        assertThat(redis.tentar("teste", r -> "valor")).isEmpty();
        assertThatThrownBy(() -> redis.exigir("teste", r -> "valor")).isInstanceOf(RedisIndisponivelException.class);
        assertThat(redis.estado()).isEqualTo("desligado");
    }

    @Test
    @DisplayName("falha abre o disjuntor: 30 s sem tentar, depois volta a tentar")
    void disjuntor() {
        RedisConnectionFactory conexao = mock(RedisConnectionFactory.class);
        when(conexao.getConnection()).thenThrow(new RedisConnectionFailureException("recusado"));
        RelogioAjustavel relogio = new RelogioAjustavel();
        RedisSeguro redis = new RedisSeguro(conexao, 30, relogio);

        assertThat(redis.estado()).isEqualTo("ok");
        assertThat(redis.tentar("teste", r -> r.opsForValue().get("x"))).isEmpty();
        assertThat(redis.estado()).isEqualTo("fora");

        relogio.avancar(Duration.ofSeconds(29));
        assertThat(redis.disponivel()).isFalse();

        relogio.avancar(Duration.ofSeconds(2));
        assertThat(redis.disponivel()).isTrue();
    }
}
