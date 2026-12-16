package com.rango.rastreador.eventos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rango.rastreador.pedido.CriarPedidoRequest;
import com.rango.rastreador.pedido.ItemPedidoRequest;
import com.rango.rastreador.pedido.PedidoRepository;
import com.rango.rastreador.pedido.PedidoService;
import com.rango.rastreador.pedido.StatusPedido;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/** O motivo do outbox: pedido e evento entram juntos ou nao entra nenhum. */
@SpringBootTest(properties = {
        "app.fila.url=amqp://localhost:1",
        "spring.datasource.url=jdbc:sqlite:target/outbox-teste.db"})
@DirtiesContext
class OutboxTransacaoIT {

    @Autowired
    private PedidoService pedidos;

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private EventoOutboxRepository outbox;

    @Autowired
    private Outbox registro;

    @Autowired
    private TransactionTemplate transacao;

    @Test
    @DisplayName("transacao desfeita depois de criar o pedido leva o evento junto")
    void desfazOsDois() {
        CriarPedidoRequest pedido = new CriarPedidoRequest("Maria", "Rua A, 1",
                List.of(new ItemPedidoRequest("Pizza", 1, new BigDecimal("54.90"))));

        transacao.executeWithoutResult(t -> {
            pedidos.criar(pedido);
            assertThat(outbox.count()).isEqualTo(1);
            t.setRollbackOnly();
        });

        assertThat(pedidoRepository.count()).isZero();
        assertThat(outbox.count()).isZero();
    }

    @Test
    @DisplayName("registrar evento fora de uma transacao falha na hora")
    void exigeTransacao() {
        assertThatThrownBy(() -> registro.registrar(1L, StatusPedido.RECEBIDO))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
