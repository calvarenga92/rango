package com.rango.rastreador.usuario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:target/sessao-teste.db")
@AutoConfigureMockMvc
class SessaoIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate banco;

    private JsonNode login;

    @BeforeEach
    void entrar() throws Exception {
        banco.update("delete from refresh_token");
        login = ler(chamar("cadastro", """
                {"nome":"Ana","email":"%s@teste.com","senha":"senha12345"}""".formatted(UUID.randomUUID()))
                .andExpect(status().isCreated()));
    }

    private ResultActions chamar(String rota, String corpo) throws Exception {
        return mockMvc.perform(post("/api/auth/" + rota).contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private ResultActions comRefresh(String rota, String refresh) throws Exception {
        return chamar(rota, json.writeValueAsString(new RefreshTokenRequest(refresh)));
    }

    private JsonNode ler(ResultActions resposta) throws Exception {
        return json.readTree(resposta.andReturn().getResponse().getContentAsString());
    }

    private static String refresh(JsonNode par) {
        return par.get("refreshToken").asText();
    }

    private void expirada(ResultActions resposta) throws Exception {
        resposta.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("SESSAO_EXPIRADA"));
    }

    /** Como se o primeiro uso tivesse sido ha um minuto, fora da tolerancia. */
    private void envelhecerUsos() {
        banco.update("update refresh_token set usado_em = ? where usado_em is not null",
                Instant.now().minusSeconds(60).toEpochMilli());
    }

    @Test
    @DisplayName("renovar devolve outro par, o token novo abre a API e o prazo da sessao nao aumenta")
    void renova() throws Exception {
        JsonNode novo = ler(comRefresh("renovar", refresh(login)).andExpect(status().isOk()));

        assertThat(refresh(novo)).isNotEqualTo(refresh(login));
        assertThat(novo.get("refreshExpiraEmSegundos").asLong())
                .isLessThanOrEqualTo(login.get("refreshExpiraEmSegundos").asLong());
        mockMvc.perform(get("/api/pedidos").header("Authorization", "Bearer " + novo.get("token").asText()))
                .andExpect(status().isOk());
        comRefresh("renovar", refresh(novo)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("token ja trocado que reaparece derruba a sessao inteira, inclusive o token mais novo")
    void reuso() throws Exception {
        JsonNode novo = ler(comRefresh("renovar", refresh(login)));
        envelhecerUsos();

        expirada(comRefresh("renovar", refresh(login)));
        expirada(comRefresh("renovar", refresh(novo)));
        assertThat(banco.queryForObject("select count(*) from refresh_token", Integer.class)).isZero();
    }

    @Test
    @DisplayName("duas abas renovando ao mesmo tempo com o mesmo token continuam logadas")
    void abasJuntas() throws Exception {
        List<Callable<Integer>> abas = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            abas.add(() -> comRefresh("renovar", refresh(login)).andReturn().getResponse().getStatus());
        }
        try (var executor = Executors.newFixedThreadPool(abas.size())) {
            for (var resposta : executor.invokeAll(abas)) {
                assertThat(resposta.get()).isEqualTo(200);
            }
        }
    }

    @Test
    @DisplayName("sair encerra so esta sessao e pode ser repetido")
    void sair() throws Exception {
        String email = json.readTree(java.util.Base64.getUrlDecoder()
                .decode(login.get("token").asText().split("\\.")[1])).get("sub").asText();
        JsonNode outroAparelho = ler(chamar("login", """
                {"email":"%s","senha":"senha12345"}""".formatted(email)));

        comRefresh("sair", refresh(login)).andExpect(status().isNoContent());
        comRefresh("sair", refresh(login)).andExpect(status().isNoContent());

        expirada(comRefresh("renovar", refresh(login)));
        comRefresh("renovar", refresh(outroAparelho)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("sessao vencida, token inventado e corpo vazio sao recusados")
    void recusas() throws Exception {
        expirada(comRefresh("renovar", "inventado"));
        comRefresh("renovar", "").andExpect(status().isBadRequest());

        banco.update("update refresh_token set expira_em = ?", Instant.now().minusSeconds(1).toEpochMilli());
        expirada(comRefresh("renovar", refresh(login)));
    }

    @Test
    @DisplayName("o banco guarda o hash, nunca o token")
    void soHash() {
        String guardado = banco.queryForObject("select hash from refresh_token", String.class);
        assertThat(guardado).hasSize(64).isNotEqualTo(refresh(login));
    }
}
