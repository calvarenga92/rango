package com.rango.rastreador.banco;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Ate a V3 o SQLite era criado pelo ddl-auto do Hibernate, sem historico. Um banco desses ja tem as
 * tabelas e a V1 falharia nele: aqui ele entra no Flyway na versao em que ja esta, sem perder dado.
 * Banco novo passa direto e recebe todas as migracoes.
 */
@Configuration
@Profile("!oracle")
public class MigracaoSqlite {

    private static final Logger log = LoggerFactory.getLogger(MigracaoSqlite.class);

    @Bean
    FlywayMigrationStrategy migrarSqlite() {
        return MigracaoSqlite::migrar;
    }

    static void migrar(Flyway flyway) {
        String versao = versaoSemHistorico(flyway);
        if (versao != null) {
            log.info("Banco anterior ao Flyway: entra no historico na versao {}", versao);
            Flyway.configure().configuration(flyway.getConfiguration()).baselineVersion(versao).load().baseline();
        }
        flyway.migrate();
    }

    /** A versao em que um banco criado pelo ddl-auto parou, ou nulo se ele e novo ou ja tem historico. */
    private static String versaoSemHistorico(Flyway flyway) {
        try (Connection conexao = flyway.getConfiguration().getDataSource().getConnection()) {
            if (existe(conexao, flyway.getConfiguration().getTable(), null) || !existe(conexao, "pedido", null)) {
                return null;
            }
            if (existe(conexao, "pedido", "versao")) {
                return "3";
            }
            return existe(conexao, "evento_outbox", null) ? "2" : "1";
        } catch (SQLException e) {
            throw new IllegalStateException("Nao foi possivel ler o schema do banco", e);
        }
    }

    private static boolean existe(Connection conexao, String tabela, String coluna) throws SQLException {
        try (ResultSet colunas = conexao.getMetaData().getColumns(null, null, tabela, coluna)) {
            return colunas.next();
        }
    }
}
