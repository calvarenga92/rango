package com.rango.rastreador.comum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    private JsonNode contrato() throws Exception {
        return json.readTree(mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private static List<String> codigosDe(JsonNode operacao) {
        List<String> codigos = new ArrayList<>();
        operacao.get("responses").fieldNames().forEachRemaining(codigos::add);
        return codigos;
    }

    @Test
    @DisplayName("o contrato abre sem token e traz todas as rotas, com os erros de cada uma")
    void contratoCompleto() throws Exception {
        JsonNode rotas = contrato().get("paths");

        List<String> nomes = new ArrayList<>();
        rotas.fieldNames().forEachRemaining(nomes::add);
        assertThat(nomes).containsExactlyInAnyOrder("/api/auth/cadastro", "/api/auth/login", "/api/auth/renovar", "/api/auth/sair", "/api/saude",
                "/api/pedidos", "/api/pedidos/{id}", "/api/pedidos/{id}/status", "/api/pedidos/{id}/reserva",
                "/api/pedidos/{id}/notificacoes");
        assertThat(codigosDe(rotas.at("/~1api~1pedidos~1{id}~1status/patch")))
                .contains("200", "400", "401", "404", "409", "412", "429", "503");
        assertThat(codigosDe(rotas.at("/~1api~1pedidos/post"))).contains("201").doesNotContain("200");
        assertThat(codigosDe(rotas.at("/~1api~1pedidos~1{id}~1reserva/delete"))).contains("204").doesNotContain("200");
        assertThat(codigosDe(rotas.at("/~1api~1saude/get"))).containsExactly("200");
    }

    @Test
    @DisplayName("token so nas rotas que pedem token, e erro sempre no formato ApiError")
    void segurancaEErro() throws Exception {
        JsonNode contrato = contrato();
        assertThat(contrato.at("/security/0").has("jwt")).isTrue();
        assertThat(contrato.at("/paths/~1api~1auth~1login/post/security")).isEmpty();
        assertThat(contrato.at("/paths/~1api~1auth~1login/post").has("security")).isTrue();
        assertThat(contrato.at("/components/schemas/ApiError/properties").has("codigo")).isTrue();
    }

    @Test
    @DisplayName("a tela da documentacao abre sem token, e o resto continua fechado")
    void tela() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/api/pedidos")).andExpect(status().isUnauthorized());
    }
}
