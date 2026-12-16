package com.rango.rastreador.metricas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AvisoExternoTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("manda o texto nos campos do Slack e do Discord")
    void envia() throws Exception {
        AtomicReference<String> corpo = new AtomicReference<>();
        HttpServer servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/", troca -> {
            corpo.set(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            troca.sendResponseHeaders(204, -1);
            troca.close();
        });
        servidor.start();
        try {
            new AvisoExterno("http://127.0.0.1:" + servidor.getAddress().getPort(), json).enviar("🔴 teste");
        } finally {
            servidor.stop(0);
        }
        assertThat(json.readTree(corpo.get()).get("text").asText()).isEqualTo("🔴 teste");
        assertThat(json.readTree(corpo.get()).get("content").asText()).isEqualTo("🔴 teste");
    }

    @Test
    @DisplayName("sem URL ou com o webhook fora, nao estoura")
    void naoEstoura() {
        assertThatCode(() -> new AvisoExterno("", json).enviar("x")).doesNotThrowAnyException();
        assertThatCode(() -> new AvisoExterno("http://127.0.0.1:1", json).enviar("x")).doesNotThrowAnyException();
        assertThatCode(() -> new AvisoExterno("nao e url", json).enviar("x")).doesNotThrowAnyException();
    }
}
