package com.rango.rastreador.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Duas pessoas com o mesmo pedido aberto: a segunda nao decide em cima do que ja mudou. */
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser
class PedidoVersaoIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PedidoRepository pedidos;

    private Pedido lido;

    @BeforeEach
    void criar() {
        Pedido pedido = new Pedido("Maria", "Rua A, 1");
        pedido.adicionarItem(new ItemPedido("Pizza", 1, new BigDecimal("54.90")));
        lido = pedidos.save(pedido);
    }

    @Test
    @DisplayName("as duas viram a versao 0: a primeira muda, a segunda recebe 412 e nada e gravado")
    void segundaPessoaRecebe412() throws Exception {
        mudar("EM_PREPARO", "\"0\"").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.versao").value(1));

        // CANCELADO seria uma transicao valida: so a versao impede
        mudar("CANCELADO", "\"0\"").andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.codigo").value("VERSAO_DESATUALIZADA"));
        assertThat(pedidos.findById(lido.getId()).orElseThrow().getStatus()).isEqualTo(StatusPedido.EM_PREPARO);

        mudar("CANCELADO", "W/\"1\"").andExpect(status().isOk());
    }

    @Test
    @DisplayName("sem If-Match, ou com *, vale so a regra de transicao")
    void semIfMatch() throws Exception {
        mudar("EM_PREPARO", null).andExpect(status().isOk());
        mudar("SAIU_PARA_ENTREGA", "*").andExpect(status().isOk());
    }

    @Test
    @DisplayName("gravar um pedido lido antes de outra mudanca e recusado pelo @Version")
    void gravacaoAtrasada() throws Exception {
        mudar("EM_PREPARO", null).andExpect(status().isOk());

        lido.alterarStatus(StatusPedido.CANCELADO);
        assertThatThrownBy(() -> pedidos.saveAndFlush(lido)).isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    @DisplayName("GET com If-None-Match: 304 sem corpo enquanto nao muda, 200 depois")
    void naoModificado() throws Exception {
        mockMvc.perform(get("/api/pedidos/{id}", lido.getId()).header("If-None-Match", "\"0\""))
                .andExpect(status().isNotModified());
        mudar("EM_PREPARO", null);
        mockMvc.perform(get("/api/pedidos/{id}", lido.getId()).header("If-None-Match", "\"0\""))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
    }

    private ResultActions mudar(String status, String ifMatch) throws Exception {
        var requisicao = patch("/api/pedidos/{id}/status", lido.getId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"%s\"}".formatted(status));
        return mockMvc.perform(ifMatch == null ? requisicao : requisicao.header("If-Match", ifMatch));
    }
}
