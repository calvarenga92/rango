package com.rango.rastreador.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser
class PedidoPaginacaoIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private PedidoRepository pedidos;

    @BeforeEach
    void seteRecebidosECincoCancelados() {
        pedidos.deleteAll();
        for (int i = 0; i < 12; i++) {
            Pedido pedido = new Pedido("Cliente " + i, "Rua " + i);
            pedido.adicionarItem(new ItemPedido("Pizza", 1, new BigDecimal("10.00")));
            pedido.adicionarItem(new ItemPedido("Suco", 1, new BigDecimal("5.00")));
            if (i >= 7) {
                pedido.alterarStatus(StatusPedido.CANCELADO);
            }
            pedidos.save(pedido);
        }
    }

    @Test
    @DisplayName("seguindo o Link ate o fim, cada pedido aparece uma vez, do mais novo para o mais antigo")
    void segueOLink() throws Exception {
        List<Long> vistos = new ArrayList<>();
        String rota = "/api/pedidos?tamanho=5";
        int paginas = 0;
        while (rota != null) {
            MockHttpServletResponse resposta = mockMvc.perform(get(rota)).andExpect(status().isOk())
                    .andExpect(header().string("X-Total-Count", "12")).andReturn().getResponse();
            for (JsonNode pedido : json.readTree(resposta.getContentAsString())) {
                vistos.add(pedido.get("id").asLong());
            }
            String link = resposta.getHeader("Link");
            rota = link == null ? null : link.substring(1, link.indexOf('>'));
            paginas++;
        }
        assertThat(paginas).isEqualTo(3);
        assertThat(vistos).hasSize(12).doesNotHaveDuplicates().isSortedAccordingTo((a, b) -> Long.compare(b, a));
    }

    @Test
    @DisplayName("filtra por mais de um status, e o Link leva o filtro junto")
    void filtraPorStatus() throws Exception {
        mockMvc.perform(get("/api/pedidos?status=CANCELADO&status=ENTREGUE&tamanho=3")).andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "5"))
                .andExpect(jsonPath("$[*].status", everyItem(is("CANCELADO"))))
                .andExpect(header().string("Link", containsString("pagina=1&tamanho=3&status=CANCELADO&status=ENTREGUE")));
    }

    @Test
    @DisplayName("sem parametros continua devolvendo a lista, e pagina depois do fim vem vazia")
    void semParametrosEDepoisDoFim() throws Exception {
        mockMvc.perform(get("/api/pedidos")).andExpect(jsonPath("$.length()").value(12))
                .andExpect(header().doesNotExist("Link"));
        mockMvc.perform(get("/api/pedidos?pagina=9")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0)).andExpect(header().string("X-Total-Count", "12"));
    }

    @Test
    @DisplayName("parametro fora do limite ou status inexistente: 400 no contrato de erro, nunca 500")
    void parametrosInvalidos() throws Exception {
        for (String parametros : List.of("tamanho=0", "tamanho=101", "pagina=-1", "pagina=2000000000", "pagina=abc",
                "status=VOANDO")) {
            mockMvc.perform(get("/api/pedidos?" + parametros)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"));
        }
        mockMvc.perform(get("/api/pedidos?tamanho=101"))
                .andExpect(jsonPath("$.detalhes[0]").value("tamanho vai de 1 a 100"));
    }
}
