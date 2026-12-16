package com.rango.rastreador.metricas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.redis.Api;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "app.metricas.token=token-de-teste",
        // o application.yml de teste substitui o principal, entao repete aqui o que o teste usa
        "management.endpoints.web.exposure.include=prometheus",
        "management.metrics.distribution.percentiles-histogram.http.server.requests=true",
        "spring.datasource.url=jdbc:sqlite:target/metricas-teste.db"})
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
class MetricasIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private ContadorRequisicoes contador;

    @Test
    @DisplayName("metricas: sem token 401, token errado 401, usuario comum 403")
    void fechada() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/prometheus").header(HttpHeaders.AUTHORIZATION, "Bearer errado"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/prometheus").header(HttpHeaders.AUTHORIZATION, Api.token(mockMvc, json)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("com o token certo vem o histograma das rotas e as metricas do negocio; o resto do actuator nao existe")
    void aberta() throws Exception {
        mockMvc.perform(get("/api/pedidos").header(HttpHeaders.AUTHORIZATION, Api.token(mockMvc, json)))
                .andExpect(status().isOk());

        String texto = mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-de-teste"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(texto).contains("http_server_requests_seconds_bucket", "uri=\"/api/pedidos\"",
                "rango_outbox_pendentes", "rango_redis_disponivel", "rango_cache_pedidos_total", "hikaricp_connections");

        mockMvc.perform(get("/actuator/env").header(HttpHeaders.AUTHORIZATION, "Bearer token-de-teste"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("erro de quem chama nao vira 500: rota 404, metodo 405, id que nao e numero 400")
    void erroDoClienteNaoContaComoErro() throws Exception {
        String token = Api.token(mockMvc, json);
        long antes = contador.agora().erros();
        mockMvc.perform(get("/api/nao-existe").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/pedidos").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(get("/api/pedidos/abc").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isBadRequest());
        assertThat(contador.agora().erros()).isEqualTo(antes);
    }

    @Test
    @DisplayName("a saude mostra os alertas e nao entra na conta das requisicoes")
    void saude() throws Exception {
        long antes = contador.agora().total();
        mockMvc.perform(get("/api/saude")).andExpect(status().isOk()).andExpect(jsonPath("$.alertas", hasSize(0)));
        assertThat(contador.agora().total()).isEqualTo(antes);
        mockMvc.perform(get("/api/pedidos")).andExpect(status().isUnauthorized());
        assertThat(contador.agora().total()).isEqualTo(antes + 1);
    }
}
