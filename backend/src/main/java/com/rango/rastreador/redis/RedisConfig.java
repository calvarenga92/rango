package com.rango.rastreador.redis;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/**
 * Conexao com o Redis so quando {@code app.redis.url} (REDIS_URL) existe.
 * Timeout curto de comando: Redis lento nao pode virar API lenta. A conexao tem prazo
 * maior porque abre uma vez so e e reaproveitada: no plano gratuito, a primeira conexao
 * depois do boot passava de 300 ms e deixava a API 30 s sem Redis a cada despertar.
 */
@Configuration
class RedisConfig {

    @Bean
    @ConditionalOnExpression("!'${app.redis.url:}'.isBlank()")
    LettuceConnectionFactory redisConnectionFactory(@Value("${app.redis.url}") String url,
                                                    @Value("${app.redis.timeout-ms:300}") long timeoutMs,
                                                    @Value("${app.redis.conexao-timeout-ms:3000}") long conexaoMs) {
        RedisURI uri = RedisURI.create(url);
        RedisStandaloneConfiguration servidor = new RedisStandaloneConfiguration(uri.getHost(), uri.getPort());
        servidor.setDatabase(uri.getDatabase());
        if (uri.getUsername() != null) {
            servidor.setUsername(uri.getUsername());
        }
        if (uri.getPassword() != null) {
            servidor.setPassword(RedisPassword.of(uri.getPassword()));
        }

        Duration timeout = Duration.ofMillis(timeoutMs);
        LettuceClientConfiguration.LettuceClientConfigurationBuilder cliente = LettuceClientConfiguration.builder()
                .commandTimeout(timeout)
                .clientOptions(ClientOptions.builder()
                        .socketOptions(SocketOptions.builder().connectTimeout(Duration.ofMillis(conexaoMs)).build())
                        .build());
        if (uri.isSsl()) {
            cliente.useSsl();
        }
        return new LettuceConnectionFactory(servidor, cliente.build());
    }
}
