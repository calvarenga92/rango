package com.rango.rastreador.banco;

import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

/** O arquivo do SQLite fica em target/ entre uma rodada e outra: cada contexto de teste comeca do zero. */
@Configuration
@Profile("!oracle")
@ConditionalOnProperty(name = "teste.banco.limpar", havingValue = "true")
class BancoLimpoNosTestes {

    @Bean
    @Primary
    FlywayMigrationStrategy limparEMigrar() {
        return (Flyway flyway) -> {
            flyway.clean();
            flyway.migrate();
        };
    }
}
