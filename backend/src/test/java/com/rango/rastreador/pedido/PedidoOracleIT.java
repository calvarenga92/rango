package com.rango.rastreador.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

/**
 * A API no Oracle de verdade: o Testcontainers sobe um Oracle 23ai Free num container,
 * o Flyway cria o schema pela migracao V1 e o Hibernate so valida (ddl-auto: validate).
 * Sem Docker na maquina, o teste e pulado em vez de quebrar o build.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("oracle")
@Testcontainers(disabledWithoutDocker = true)
class PedidoOracleIT {

    @Container
    @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Autowired
    private PedidoService pedidoService;

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void limpar() {
        pedidoRepository.deleteAll();
    }

    @Test
    @DisplayName("o Flyway aplica as migracoes ate a V2 no Oracle e o Hibernate valida o schema")
    void schemaPorMigracao() {
        Integer versao = jdbc.queryForObject(
                "select max(to_number(\"version\")) from \"flyway_schema_history\" where \"success\" = 1", Integer.class);
        assertThat(versao).isEqualTo(2);
    }

    @Test
    @DisplayName("cria e lista pedidos no Oracle com 1 query só (sem N+1)")
    void criaEListaSemNMaisUm() {
        for (int i = 1; i <= 3; i++) {
            Pedido pedido = new Pedido("Cliente " + i, "Rua " + i);
            pedido.adicionarItem(new ItemPedido("Pizza", 1, new BigDecimal("54.90")));
            pedido.adicionarItem(new ItemPedido("Suco", 2, new BigDecimal("9.50")));
            pedidoRepository.save(pedido);
        }
        Statistics estatisticas = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        estatisticas.clear();

        List<PedidoResponse> pedidos = pedidoService.listar();

        assertThat(pedidos).hasSize(3);
        assertThat(pedidos.get(0).valorTotal()).isEqualByComparingTo("73.90");
        assertThat(estatisticas.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("a constraint do Oracle barra status fora do enum")
    void checkConstraintDoStatus() {
        Pedido pedido = new Pedido("Cliente", "Rua");
        pedido.adicionarItem(new ItemPedido("Pizza", 1, new BigDecimal("10.00")));
        Long id = pedidoRepository.save(pedido).getId();

        assertThatThrownBy(() -> jdbc.update("update pedido set status = 'VOANDO' where id = ?", id))
                .hasMessageContaining("CK_PEDIDO_STATUS");
    }
}
