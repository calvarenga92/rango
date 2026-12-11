package com.rango.rastreador.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.pedido.PedidoCache;
import com.rango.rastreador.pedido.PedidoRepository;
import org.junit.jupiter.api.BeforeEach;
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
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Os usos do Redis contra um Redis de verdade num container (Testcontainers).
 * Sem Docker na maquina o teste e pulado; no CI do GitHub ele roda (e a esteira confere que rodou).
 */
@SpringBootTest(properties = "app.reserva.ttl-segundos=2")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class RedisIT {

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

    @Autowired
    private PedidoCache cache;

    @Autowired
    private PedidoRepository pedidoRepository;

    private String token;

    @BeforeEach
    void autenticar() throws Exception {
        token = Api.token(mockMvc, json);
    }

    private long criar(String corpo) throws Exception {
        String r = mockMvc.perform(Api.novoPedido(token, null, corpo)).andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("id").asLong();
    }

    private void mudarStatus(String quem, long id, String novo, int esperado) throws Exception {
        mockMvc.perform(patch("/api/pedidos/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, quem)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"%s\"}".formatted(novo)))
                .andExpect(status().is(esperado));
    }

    // 1. cache

    @Test
    @DisplayName("cache: a 2a leitura do pedido vem do Redis, e mudar o status invalida")
    void cacheEInvalidacao() throws Exception {
        long id = criar(Api.PEDIDO);
        long acertos = cache.acertos();
        long faltas = cache.faltas();

        mockMvc.perform(get("/api/pedidos/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk()).andExpect(header().string("X-Cache", "MISS"));
        mockMvc.perform(get("/api/pedidos/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk()).andExpect(header().string("X-Cache", "HIT"));
        assertThat(cache.faltas() - faltas).isEqualTo(1);
        assertThat(cache.acertos() - acertos).isEqualTo(1);

        mudarStatus(token, id, "EM_PREPARO", 200);

        // sem invalidacao, esta leitura devolveria RECEBIDO do cache
        mockMvc.perform(get("/api/pedidos/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.status").value("EM_PREPARO"));
    }

    // 3. idempotencia

    @Test
    @DisplayName("idempotencia: reenviar com a mesma chave devolve o MESMO pedido e nao cria outro")
    void reenvioNaoDuplica() throws Exception {
        long antes = pedidoRepository.count();

        String primeiro = mockMvc.perform(Api.novoPedido(token, "pedido-abc-1", Api.PEDIDO))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "false"))
                .andReturn().getResponse().getContentAsString();
        String segundo = mockMvc.perform(Api.novoPedido(token, "pedido-abc-1", Api.PEDIDO))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andReturn().getResponse().getContentAsString();

        assertThat(json.readTree(segundo).get("id")).isEqualTo(json.readTree(primeiro).get("id"));
        assertThat(pedidoRepository.count()).isEqualTo(antes + 1);
    }

    @Test
    @DisplayName("idempotencia: mesma chave com outro corpo responde 422 CHAVE_IDEMPOTENCIA_REUTILIZADA")
    void chaveReutilizada() throws Exception {
        mockMvc.perform(Api.novoPedido(token, "pedido-xyz", Api.PEDIDO)).andExpect(status().isCreated());

        mockMvc.perform(Api.novoPedido(token, "pedido-xyz", Api.OUTRO_PEDIDO))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CHAVE_IDEMPOTENCIA_REUTILIZADA"));
    }

    @Test
    @DisplayName("idempotencia: a chave e por usuario (outra pessoa com a mesma chave cria o dela)")
    void chavePorUsuario() throws Exception {
        String outro = Api.token(mockMvc, json);
        String a = mockMvc.perform(Api.novoPedido(token, "mesma-chave", Api.PEDIDO))
                .andReturn().getResponse().getContentAsString();
        String b = mockMvc.perform(Api.novoPedido(outro, "mesma-chave", Api.PEDIDO))
                .andExpect(header().string("Idempotency-Replayed", "false"))
                .andReturn().getResponse().getContentAsString();

        assertThat(json.readTree(a).get("id")).isNotEqualTo(json.readTree(b).get("id"));
    }

    @Test
    @DisplayName("idempotencia: chave fora do formato responde 400 DADOS_INVALIDOS")
    void chaveInvalida() throws Exception {
        mockMvc.perform(Api.novoPedido(token, "tem espaço", Api.PEDIDO))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"));
    }

    // 4. reserva com prazo

    @Test
    @DisplayName("reserva: quem reservou muda o status; outra pessoa leva 409 PEDIDO_RESERVADO")
    void reservaBloqueiaOutraPessoa() throws Exception {
        String outro = Api.token(mockMvc, json);
        long id = criar(Api.PEDIDO);

        mockMvc.perform(post("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pedidoId").value(id));

        mockMvc.perform(post("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, outro))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("PEDIDO_RESERVADO"));
        mockMvc.perform(get("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.reservado").value(true))
                .andExpect(jsonPath("$.suaReserva").value(true))
                .andExpect(jsonPath("$.segundosRestantes").value(org.hamcrest.Matchers.greaterThan(0)));
        mockMvc.perform(get("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, outro))
                .andExpect(jsonPath("$.reservado").value(true))
                .andExpect(jsonPath("$.suaReserva").value(false));
        mudarStatus(outro, id, "EM_PREPARO", 409);
        mockMvc.perform(delete("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, outro))
                .andExpect(status().isConflict());

        mudarStatus(token, id, "EM_PREPARO", 200);
        // mudar o status libera a reserva de quem mudou
        mudarStatus(outro, id, "SAIU_PARA_ENTREGA", 200);
    }

    @Test
    @DisplayName("reserva: o dono libera e a outra pessoa consegue reservar")
    void donoLibera() throws Exception {
        String outro = Api.token(mockMvc, json);
        long id = criar(Api.PEDIDO);

        mockMvc.perform(post("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, outro))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("reserva: expira sozinha pelo TTL, sem ninguem liberar")
    void reservaExpira() throws Exception {
        String outro = Api.token(mockMvc, json);
        long id = criar(Api.PEDIDO);

        mockMvc.perform(post("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
        mudarStatus(outro, id, "EM_PREPARO", 409);

        Thread.sleep(2_300); // TTL de teste: 2 s

        mockMvc.perform(get("/api/pedidos/" + id + "/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.reservado").value(false));
        mudarStatus(outro, id, "EM_PREPARO", 200);
    }

    @Test
    @DisplayName("reserva de pedido que nao existe responde 404 PEDIDO_NAO_ENCONTRADO")
    void reservaPedidoInexistente() throws Exception {
        mockMvc.perform(post("/api/pedidos/999999/reserva").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("PEDIDO_NAO_ENCONTRADO"));
    }

    @Test
    @DisplayName("saude mostra o Redis ok")
    void saude() throws Exception {
        mockMvc.perform(get("/api/saude")).andExpect(jsonPath("$.redis").value("ok"));
    }
}
