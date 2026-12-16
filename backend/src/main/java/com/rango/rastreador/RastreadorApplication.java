package com.rango.rastreador;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;

/** O RabbitMQ e montado pela FilaConfig so quando AMQP_URL existe; a autoconfiguracao iria para localhost. */
@SpringBootApplication(exclude = RabbitAutoConfiguration.class)
public class RastreadorApplication {

    public static void main(String[] args) {
        SpringApplication.run(RastreadorApplication.class, args);
    }
}
