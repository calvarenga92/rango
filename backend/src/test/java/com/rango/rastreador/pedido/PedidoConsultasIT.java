package com.rango.rastreador.pedido;

import static org.assertj.core.api.Assertions.assertThat;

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

/**
 * Garante que a listagem não cai no problema N+1: com N pedidos, cada um com itens,
 * são sempre no máximo 3 queries: os ids da página, o total e os pedidos com itens (join fetch).
 * Se alguém trocar a query por um findAll() simples, este teste quebra.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class PedidoConsultasIT {

    @Autowired
    private PedidoService pedidoService;

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Statistics estatisticas;

    @BeforeEach
    void prepararPedidos() {
        pedidoRepository.deleteAll();
        for (int i = 1; i <= 5; i++) {
            Pedido pedido = new Pedido("Cliente " + i, "Rua " + i);
            pedido.adicionarItem(new ItemPedido("Pizza", 1, new BigDecimal("54.90")));
            pedido.adicionarItem(new ItemPedido("Refrigerante", 2, new BigDecimal("12.50")));
            pedidoRepository.save(pedido);
        }
        estatisticas = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        estatisticas.clear();
    }

    @Test
    @DisplayName("listar 5 pedidos com itens faz 2 queries (ids e itens), sem N+1")
    void listarSemNMaisUm() {
        List<PedidoResponse> pedidos = pedidoService.listar(List.of(), 0, 20).pedidos();

        assertThat(pedidos).hasSize(5);
        assertThat(pedidos).allSatisfy(p -> assertThat(p.itens()).hasSize(2));
        assertThat(estatisticas.getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("a pagina e cortada no banco: so os pedidos pedidos sao carregados")
    void paginaCortadaNoBanco() {
        PaginaPedidos pagina = pedidoService.listar(List.of(), 0, 2);

        assertThat(pagina.pedidos()).hasSize(2).allSatisfy(p -> assertThat(p.itens()).hasSize(2));
        assertThat(pagina.total()).isEqualTo(5);
        assertThat(pagina.temProxima()).isTrue();
        assertThat(estatisticas.getPrepareStatementCount()).isEqualTo(3);
        assertThat(estatisticas.getEntityLoadCount()).isEqualTo(6); // 2 pedidos + 4 itens
    }

    @Test
    @DisplayName("buscar um pedido por id traz os itens na mesma query")
    void buscarPorIdSemNMaisUm() {
        Long id = pedidoRepository.findAll().get(0).getId();
        estatisticas.clear();

        PedidoResponse pedido = pedidoService.buscarPorId(id);

        assertThat(pedido.itens()).hasSize(2);
        assertThat(estatisticas.getPrepareStatementCount()).isEqualTo(1);
    }
}
