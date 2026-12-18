package com.rango.rastreador.banco;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Arrays;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Banco que o ddl-auto deixou em cada fase do projeto tem que chegar a versao atual com os dados. */
class MigracaoSqliteTest {

    private static final String ULTIMA = "5";

    @TempDir
    Path pasta;

    private Flyway flyway() {
        return Flyway.configure()
                .dataSource("jdbc:sqlite:" + pasta.resolve("banco.db"), null, null)
                .locations("classpath:db/migration/sqlite")
                .load();
    }

    private void executar(String... comandos) throws Exception {
        try (var conexao = DriverManager.getConnection("jdbc:sqlite:" + pasta.resolve("banco.db"));
             var sql = conexao.createStatement()) {
            for (String comando : comandos) {
                sql.execute(comando);
            }
        }
    }

    @Test
    @DisplayName("banco novo recebe todas as migracoes e ligar de novo nao muda nada")
    void bancoNovo() {
        MigracaoSqlite.migrar(flyway());
        MigracaoSqlite.migrar(flyway());

        assertThat(flyway().info().current().getVersion().getVersion()).isEqualTo(ULTIMA);
        assertThat(flyway().info().pending()).isEmpty();
        assertThat(Arrays.stream(flyway().info().applied()).map(m -> m.getVersion().getVersion()))
                .containsExactly("1", "2", "3", "4", "5");
    }

    @ParameterizedTest(name = "parado na V{0}")
    @CsvSource({"1", "2", "3"})
    @DisplayName("banco sem historico entra na versao em que parou e mantem os pedidos")
    void bancoAntigo(int versao) throws Exception {
        executar("create table usuario (id integer, email varchar(255) not null unique, nome varchar(255) not null, "
                        + "senha_hash varchar(255) not null, primary key (id))",
                "create table pedido (id integer, atualizado_em timestamp not null, cliente varchar(255) not null, "
                        + "criado_em timestamp not null, endereco_entrega varchar(255) not null, "
                        + "status varchar(20) not null, primary key (id))",
                "create table item_pedido (id integer, descricao varchar(255) not null, "
                        + "preco_unitario numeric(10,2) not null, quantidade integer not null, "
                        + "pedido_id bigint not null, primary key (id))",
                "insert into pedido values (7, 1765900000000, 'Maria', 1765900000000, 'Rua A, 1', 'RECEBIDO')");
        if (versao >= 2) {
            executar("create table evento_outbox (id integer, conteudo varchar(1000) not null, criado_em timestamp not null, "
                            + "evento_id varchar(36) not null unique, publicado_em timestamp, primary key (id))",
                    "create table notificacao (id integer, criada_em timestamp not null, evento_id varchar(36) not null unique, "
                            + "mensagem varchar(255) not null, pedido_id bigint not null, primary key (id))");
        }
        if (versao >= 3) {
            executar("alter table pedido add column versao bigint default 0 not null");
        }

        MigracaoSqlite.migrar(flyway());

        assertThat(flyway().info().current().getVersion().getVersion()).isEqualTo(ULTIMA);
        try (var conexao = DriverManager.getConnection("jdbc:sqlite:" + pasta.resolve("banco.db"));
             var sql = conexao.createStatement();
             var linha = sql.executeQuery("select cliente, versao from pedido where id = 7")) {
            assertThat(linha.next()).isTrue();
            assertThat(linha.getString("cliente")).isEqualTo("Maria");
            assertThat(linha.getLong("versao")).isZero();
        }
    }
}
