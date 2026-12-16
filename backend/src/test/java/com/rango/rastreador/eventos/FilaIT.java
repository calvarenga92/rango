package com.rango.rastreador.eventos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.redis.Api;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * O caminho inteiro contra um RabbitMQ de verdade (Testcontainers): pedido, outbox, fila, aviso.
 * Sem Docker na maquina o teste e pulado; no CI ele roda (e a esteira confere que rodou).
 */
@SpringBootTest(properties = {
        "app.fila.intervalo-ms=200",
        "spring.datasource.url=jdbc:sqlite:target/fila-teste.db"})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
class FilaIT {

    private static final Duration PRAZO = Duration.ofSeconds(30);

    @Container
    static RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:4-alpine");

    @DynamicPropertySource
    static void filaUrl(DynamicPropertyRegistry registro) {
        registro.add("app.fila.url", () -> "amqp://%s:%s@%s:%d".formatted(rabbitmq.getAdminUsername(),
                rabbitmq.getAdminPassword(), rabbitmq.getHost(), rabbitmq.getAmqpPort()));
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private EventoOutboxRepository outbox;

    @Autowired
    private NotificacaoService notificacoes;

    @Autowired
    private RabbitTemplate rabbit;

    private String token;

    @BeforeEach
    void autenticar() throws Exception {
        token = Api.token(mockMvc, json);
    }

    private long criar() throws Exception {
        String r = mockMvc.perform(Api.novoPedido(token, null, Api.PEDIDO)).andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("id").asLong();
    }

    private void esperaAvisos(long pedido, int quantos) {
        await().atMost(PRAZO).untilAsserted(() -> assertThat(notificacoes.doPedido(pedido)).hasSize(quantos));
    }

    @Test
    @DisplayName("pedido criado vira aviso pela fila e o evento fica marcado como publicado")
    void caminhoInteiro() throws Exception {
        long id = criar();
        esperaAvisos(id, 1);
        await().atMost(PRAZO).until(() -> outbox.countByPublicadoEmIsNull() == 0);
    }

    @Test
    @DisplayName("mensagem repetida na fila nao repete o aviso")
    void repetida() throws Exception {
        long id = criar();
        esperaAvisos(id, 1);
        List<EventoOutbox> eventos = outbox.findAll();
        String conteudo = eventos.get(eventos.size() - 1).getConteudo();
        rabbit.send(FilaConfig.EXCHANGE, FilaConfig.ROTA_STATUS, mensagem(conteudo));
        rabbit.send(FilaConfig.EXCHANGE, FilaConfig.ROTA_STATUS, mensagem(conteudo));

        // um pedido novo entra depois na mesma fila: quando o aviso dele chega, as repetidas ja passaram
        esperaAvisos(criar(), 1);
        assertThat(notificacoes.doPedido(id)).hasSize(1);
    }

    @Test
    @DisplayName("mensagem quebrada vai para a fila de falhas e nao trava as outras")
    void quebrada() throws Exception {
        rabbit.send(FilaConfig.EXCHANGE, FilaConfig.ROTA_STATUS, mensagem("isto nao e json"));
        esperaAvisos(criar(), 1);

        Message falha = rabbit.receive(FilaConfig.FILA_FALHAS, PRAZO.toMillis());
        assertThat(falha).isNotNull();
        assertThat(new String(falha.getBody(), StandardCharsets.UTF_8)).isEqualTo("isto nao e json");
    }

    @Test
    @DisplayName("RabbitMQ cai, o pedido e criado mesmo assim, e o aviso sai quando ele volta")
    void caiEVolta() throws Exception {
        rabbitmq.execInContainer("rabbitmqctl", "stop_app");
        long id;
        try {
            id = criar();
            assertThat(notificacoes.doPedido(id)).isEmpty();
            assertThat(outbox.countByPublicadoEmIsNull()).isPositive();
        } finally {
            rabbitmq.execInContainer("rabbitmqctl", "start_app");
        }
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(notificacoes.doPedido(id)).hasSize(1));
    }

    private static Message mensagem(String corpo) {
        return MessageBuilder.withBody(corpo.getBytes(StandardCharsets.UTF_8)).build();
    }
}
