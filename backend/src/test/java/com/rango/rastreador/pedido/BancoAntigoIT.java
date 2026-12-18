package com.rango.rastreador.pedido;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A API ligada num banco criado pelo ddl-auto, de antes do Flyway e da coluna versao. */
@SpringBootTest(properties = "teste.banco.limpar=false")
class BancoAntigoIT {

    @Autowired
    private PedidoService pedidos;

    @DynamicPropertySource
    static void bancoSemVersao(DynamicPropertyRegistry propriedades) throws Exception {
        Path arquivo = Path.of("target/banco-antigo-teste.db");
        Files.deleteIfExists(arquivo);
        String url = "jdbc:sqlite:" + arquivo;
        try (var conexao = DriverManager.getConnection(url); var sql = conexao.createStatement()) {
            sql.execute("create table usuario (id integer, email varchar(255) not null unique, "
                    + "nome varchar(255) not null, senha_hash varchar(255) not null, primary key (id))");
            sql.execute("create table item_pedido (id integer, descricao varchar(255) not null, "
                    + "preco_unitario numeric(10,2) not null, quantidade integer not null, "
                    + "pedido_id bigint not null, primary key (id))");
            sql.execute("create table pedido (id integer primary key, atualizado_em timestamp not null, "
                    + "cliente varchar(255) not null, criado_em timestamp not null, "
                    + "endereco_entrega varchar(255) not null, status varchar(20) not null)");
            sql.execute("insert into pedido values (1, 1765900000000, 'Maria', 1765900000000, 'Rua A, 1', 'RECEBIDO')");
        }
        propriedades.add("spring.datasource.url", () -> url);
    }

    @Test
    @DisplayName("pedido de antes da coluna versao ganha 0 e continua mudando de status")
    void pedidoAntigo() {
        assertThat(pedidos.buscarPorId(1L).versao()).isZero();
        assertThat(pedidos.atualizarStatus(1L, StatusPedido.EM_PREPARO).versao()).isEqualTo(1);
    }
}
