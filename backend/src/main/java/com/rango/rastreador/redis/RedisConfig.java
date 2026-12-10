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
 * Timeout curto de comando e de conexao: Redis lento nao pode virar API lenta.
 */
@Configuration
class RedisConfig {

    @Bean
    @ConditionalOnExpression("!'${app.redis.url:}'.isBlank()")
    LettuceConnectionFactory redisConnectionFactory(@Value("${app.redis.url}") String url,
                                                    @Value("${app.redis.timeout-ms:300}") long timeoutMs) {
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
                        .socketOptions(SocketOptions.builder().connectTimeout(timeout).build())
                        .build());
        if (uri.isSsl()) {
            cliente.useSsl();
        }
        return new LettuceConnectionFactory(servidor, cliente.build());
    }
}
