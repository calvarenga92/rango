package com.rango.rastreador.pedido;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Achado no teste de carga: duas mudancas de status ao mesmo tempo davam 500 (SQLITE_BUSY). */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:target/concorrencia-teste.db")
class PedidoConcorrenciaIT {

    private static final int AO_MESMO_TEMPO = 8;

    @Autowired
    private PedidoService pedidos;

    @RepeatedTest(5)
    @DisplayName("8 pessoas mudam o mesmo pedido juntas: uma consegue, as outras recebem transicao invalida")
    void mesmoPedido() throws Exception {
        long id = criar();
        List<String> resultados = juntos(() -> {
            pedidos.atualizarStatus(id, StatusPedido.EM_PREPARO);
            return "mudou";
        });
        assertThat(resultados).filteredOn("mudou"::equals).hasSize(1);
        assertThat(resultados).filteredOn("TransicaoInvalidaException"::equals).hasSize(AO_MESMO_TEMPO - 1);
    }

    @RepeatedTest(5)
    @DisplayName("8 pessoas mudam pedidos diferentes juntas: todas conseguem")
    void pedidosDiferentes() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < AO_MESMO_TEMPO; i++) {
            ids.add(criar());
        }
        var fila = new java.util.concurrent.ConcurrentLinkedQueue<>(ids);
        List<String> resultados = juntos(() -> {
            pedidos.atualizarStatus(fila.poll(), StatusPedido.EM_PREPARO);
            return "mudou";
        });
        assertThat(resultados).containsOnly("mudou").hasSize(AO_MESMO_TEMPO);
    }

    private long criar() {
        return pedidos.criar(new CriarPedidoRequest("Maria", "Rua A, 1",
                List.of(new ItemPedidoRequest("Pizza", 1, new BigDecimal("54.90"))))).id();
    }

    private static List<String> juntos(Callable<String> acao) throws Exception {
        CountDownLatch largada = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(AO_MESMO_TEMPO)) {
            List<Future<String>> futuros = new ArrayList<>();
            for (int i = 0; i < AO_MESMO_TEMPO; i++) {
                futuros.add(pool.submit(() -> {
                    largada.await();
                    try {
                        return acao.call();
                    } catch (Exception e) {
                        return e.getClass().getSimpleName();
                    }
                }));
            }
            largada.countDown();
            List<String> resultados = new ArrayList<>();
            for (Future<String> f : futuros) {
                resultados.add(f.get());
            }
            return resultados;
        }
    }
}
