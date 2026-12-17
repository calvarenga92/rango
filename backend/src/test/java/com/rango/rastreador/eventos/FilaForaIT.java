package com.rango.rastreador.eventos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.pedido.StatusPedido;
import com.rango.rastreador.redis.Api;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

/**
 * RabbitMQ configurado mas FORA (porta sem nada ouvindo): o pedido segue e o evento espera no banco.
 * Roda em qualquer maquina, sem Docker. Banco proprio, porque o publicador fica rodando ao fundo.
 */
@SpringBootTest(properties = {
        "app.fila.url=amqp://localhost:1",
        "app.fila.intervalo-ms=200",
        "spring.datasource.url=jdbc:sqlite:target/fila-fora-teste.db"})
@AutoConfigureMockMvc
@DirtiesContext
class FilaForaIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private EventoOutboxRepository outbox;

    @Autowired
    private NotificacaoService notificacoes;

    private String token;

    @BeforeEach
    void autenticar() throws Exception {
        outbox.deleteAll();
        token = Api.token(mockMvc, json);
    }

    private long criar() throws Exception {
        String r = mockMvc.perform(Api.novoPedido(token, null, Api.PEDIDO))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("id").asLong();
    }

    private void mudarStatus(long id, String novo, int esperado) throws Exception {
        mockMvc.perform(patch("/api/pedidos/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"%s\"}".formatted(novo)))
                .andExpect(status().is(esperado));
    }

    @Test
    @DisplayName("sem a fila o pedido e criado e muda de status; os eventos ficam guardados")
    void pedidoSegueSemFila() throws Exception {
        long id = criar();
        mudarStatus(id, "EM_PREPARO", 200);

        assertThat(outbox.countByPublicadoEmIsNull()).isEqualTo(2);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                mockMvc.perform(get("/api/saude")).andExpect(jsonPath("$.fila").value("fora")));
        assertThat(outbox.countByPublicadoEmIsNull()).isEqualTo(2);
    }

    @Test
    @DisplayName("mudanca recusada (409) nao deixa evento")
    void mudancaRecusadaNaoGeraEvento() throws Exception {
        long id = criar();
        mudarStatus(id, "ENTREGUE", 409);
        assertThat(outbox.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("o mesmo evento entregue duas vezes vira um aviso so")
    void eventoRepetido() throws Exception {
        long id = criar();
        EventoPedido evento = new EventoPedido("repetido-1", id, StatusPedido.SAIU_PARA_ENTREGA, Instant.now(), null);
        notificacoes.registrar(evento);
        notificacoes.registrar(evento);

        mockMvc.perform(get("/api/pedidos/" + id + "/notificacoes").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].mensagem").value("Seu pedido saiu para entrega."));
    }
}
