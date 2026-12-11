package com.rango.rastreador.redis;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Redis configurado mas FORA (porta sem nada ouvindo): a API tem que seguir funcionando.
 * Roda em qualquer maquina, sem Docker.
 */
@SpringBootTest(properties = "app.redis.url=redis://localhost:1")
@AutoConfigureMockMvc
class RedisForaIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    private String token;

    @BeforeEach
    void autenticar() throws Exception {
        token = Api.token(mockMvc, json);
    }

    @Test
    @DisplayName("sem Redis o pedido e criado, lido e muda de status (cache, limite e idempotencia saem do caminho)")
    void apiSegueSemRedis() throws Exception {
        String criado = mockMvc.perform(Api.novoPedido(token, "chave-1", Api.PEDIDO))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(criado).get("id").asLong();

        mockMvc.perform(get("/api/pedidos/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "BYPASS"))
                .andExpect(jsonPath("$.status").value("RECEBIDO"));

        mockMvc.perform(patch("/api/pedidos/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"EM_PREPARO\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("reserva sem Redis responde 503 SERVICO_INDISPONIVEL, nunca 'reservado' de mentira")
    void reservaIndisponivel() throws Exception {
        String criado = mockMvc.perform(Api.novoPedido(token, null, Api.PEDIDO))
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(criado).get("id").asLong();

        mockMvc.perform(post("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("SERVICO_INDISPONIVEL"));
        mockMvc.perform(get("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isServiceUnavailable());

        mockMvc.perform(get("/api/saude"))
                .andExpect(jsonPath("$.redis").value("fora"));
    }
}
