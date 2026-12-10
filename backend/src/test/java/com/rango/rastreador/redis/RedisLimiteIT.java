package com.rango.rastreador.redis;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Limite de requisicoes com limites baixos, contra um Redis de verdade. */
@SpringBootTest(properties = {"app.limite.anonimo-por-minuto=3", "app.limite.autenticado-por-minuto=5"})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class RedisLimiteIT {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void redisUrl(DynamicPropertyRegistry registro) {
        registro.add("app.redis.url", () -> "redis://%s:%d".formatted(redis.getHost(), redis.getMappedPort(6379)));
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    private static MockHttpServletRequestBuilder login(String ip) {
        return post("/api/auth/login")
                .with(r -> {
                    r.setRemoteAddr(ip);
                    return r;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ninguem@teste.com\",\"senha\":\"errada123\"}");
    }

    @Test
    @DisplayName("anonimo: a 4a tentativa de login no minuto, do mesmo IP, leva 429 com Retry-After")
    void forcaBrutaNoLogin() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(login("10.1.1.1")).andExpect(status().isUnauthorized());
        }
        mockMvc.perform(login("10.1.1.1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("LIMITE_REQUISICOES"))
                .andExpect(header().exists("Retry-After"));

        // outro IP tem a propria cota
        mockMvc.perform(login("10.2.2.2")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("logado: conta por usuario, e trocar de IP nao fura o limite")
    void porUsuario() throws Exception {
        String token = Api.token(mockMvc, json); // cadastro conta no IP padrao, nao no usuario

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/api/pedidos").header(HttpHeaders.AUTHORIZATION, token)
                            .with(r -> {
                                r.setRemoteAddr("10.9.9." + System.nanoTime() % 200);
                                return r;
                            }))
                    .andExpect(status().isOk())
                    .andExpect(header().exists("X-RateLimit-Remaining"));
        }
        mockMvc.perform(get("/api/pedidos").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("LIMITE_REQUISICOES"));
    }

    @Test
    @DisplayName("saude fica fora do limite (o Render chama sem parar)")
    void saudeSemLimite() throws Exception {
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(get("/api/saude")).andExpect(status().isOk());
        }
    }
}
