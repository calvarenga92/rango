package com.rango.rastreador.comum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.eventos.EventoOutbox;
import com.rango.rastreador.eventos.EventoOutboxRepository;
import com.rango.rastreador.eventos.NotificacaoService;
import com.rango.rastreador.redis.Api;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** Um codigo por requisicao: o mesmo na resposta, nas linhas de log e no evento que vai para a fila. */
@SpringBootTest(properties = {
        "app.fila.url=amqp://localhost:1", // porta sem RabbitMQ: o evento fica guardado na outbox
        "logging.level.com.rango=info",
        "spring.datasource.url=jdbc:sqlite:target/rastreio-teste.db"})
@AutoConfigureMockMvc
@DirtiesContext
class RastreioIT {

    private static final String CODIGO = "pedido-da-maria-01";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private EventoOutboxRepository outbox;

    @MockitoSpyBean
    private NotificacaoService notificacoes;

    private final Logger logger = (Logger) LoggerFactory.getLogger("com.rango");
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();

    @BeforeEach
    void ouvirLog() {
        log.start();
        logger.addAppender(log);
    }

    @AfterEach
    void soltarLog() {
        logger.detachAppender(log);
    }

    @Test
    @DisplayName("sem codigo a API cria um; com codigo valido, usa o que veio; e a thread fica limpa")
    void codigoDaResposta() throws Exception {
        String a = codigoGerado();
        assertThat(a).matches("[0-9a-f]{12}").isNotEqualTo(codigoGerado());

        mockMvc.perform(get("/api/saude").header(RastreioFilter.CABECALHO, CODIGO))
                .andExpect(header().string(RastreioFilter.CABECALHO, CODIGO));
        assertThat(MDC.get(RastreioFilter.RASTREIO)).isNull();
    }

    @Test
    @DisplayName("codigo que tenta forjar uma linha de log e trocado por um novo")
    void codigoForjado() throws Exception {
        for (String ruim : List.of("abc12345\nERROR tudo caiu", "abc12345 ERROR", "curto", "x".repeat(65))) {
            mockMvc.perform(get("/api/pedidos").header(RastreioFilter.CABECALHO, ruim))
                    .andExpect(header().string(RastreioFilter.CABECALHO, org.hamcrest.Matchers.matchesPattern("[0-9a-f]{12}")));
        }
        assertThat(log.list).filteredOn(l -> l.getFormattedMessage().startsWith("GET ")).hasSize(4).allSatisfy(l ->
                assertThat(l.getMDCPropertyMap().get(RastreioFilter.RASTREIO)).matches("[0-9a-f]{12}"));
    }

    @Test
    @DisplayName("401 sai no formato ApiError com o codigo, e a linha da requisicao nao leva a query")
    void naoAutenticado() throws Exception {
        mockMvc.perform(get("/api/pedidos?busca=segredo").header(RastreioFilter.CABECALHO, CODIGO))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(RastreioFilter.CABECALHO, CODIGO))
                .andExpect(jsonPath("$.codigo").value("NAO_AUTENTICADO"))
                .andExpect(jsonPath("$.momento").exists())
                .andExpect(jsonPath("$.rastreio").value(CODIGO));
        assertThat(linhaComCodigo("GET /api/pedidos 401")).doesNotContain("segredo");
    }

    @Test
    @DisplayName("erro 500: o codigo que a pessoa recebe e o mesmo da linha com a causa")
    void erroInterno() throws Exception {
        String token = Api.token(mockMvc, json);
        doThrow(new IllegalStateException("quebrou")).when(notificacoes).doPedido(anyLong());

        mockMvc.perform(get("/api/pedidos/1/notificacoes").header(HttpHeaders.AUTHORIZATION, token)
                        .header(RastreioFilter.CABECALHO, CODIGO))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.rastreio").value(CODIGO));
        linhaComCodigo("Erro nao tratado");
        linhaComCodigo("GET /api/pedidos/1/notificacoes 500");
    }

    @Test
    @DisplayName("o evento do pedido guarda o codigo da requisicao que o criou")
    void eventoDaFila() throws Exception {
        mockMvc.perform(Api.novoPedido(Api.token(mockMvc, json), null, Api.PEDIDO)
                .header(RastreioFilter.CABECALHO, CODIGO)).andExpect(status().isCreated());

        assertThat(outbox.findAll()).extracting(EventoOutbox::getConteudo)
                .singleElement().satisfies(c -> assertThat(json.readTree(c).get("rastreio").asText()).isEqualTo(CODIGO));
    }

    /** A unica linha que comeca assim, conferindo que saiu com o codigo da requisicao. */
    private String linhaComCodigo(String comeco) {
        List<ILoggingEvent> linhas = log.list.stream()
                .filter(l -> l.getFormattedMessage().startsWith(comeco)).toList();
        assertThat(linhas).singleElement().satisfies(l ->
                assertThat(l.getMDCPropertyMap()).containsEntry(RastreioFilter.RASTREIO, CODIGO));
        return linhas.get(0).getFormattedMessage();
    }

    private String codigoGerado() throws Exception {
        return mockMvc.perform(get("/api/saude")).andReturn().getResponse().getHeader(RastreioFilter.CABECALHO);
    }
}
