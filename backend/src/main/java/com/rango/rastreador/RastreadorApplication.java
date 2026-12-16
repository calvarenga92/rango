package com.rango.rastreador;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.core.Ordered;
import org.springframework.retry.annotation.EnableRetry;

/**
 * O RabbitMQ e montado pela FilaConfig so quando AMQP_URL existe; a autoconfiguracao iria para localhost.
 * A nova tentativa fica POR FORA da transacao: cada uma abre a sua.
 */
@EnableRetry(order = Ordered.LOWEST_PRECEDENCE - 1)
@SpringBootApplication(exclude = RabbitAutoConfiguration.class)
public class RastreadorApplication {

    public static void main(String[] args) {
        SpringApplication.run(RastreadorApplication.class, args);
    }
}
