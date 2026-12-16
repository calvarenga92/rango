package com.rango.rastreador.metricas;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Manda o alerta para um webhook do Slack ou do Discord. Sem ALERTA_URL o alerta fica so no log. */
@Component
public class AvisoExterno {

    private static final Logger log = LoggerFactory.getLogger(AvisoExterno.class);

    private final String url;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public AvisoExterno(@Value("${app.alerta.url:}") String url, ObjectMapper json) {
        this.url = url;
        this.json = json;
    }

    void enviar(String texto) {
        if (url.isBlank()) {
            return;
        }
        try {
            // o Slack le "text" e o Discord le "content"; cada um ignora o outro
            String corpo = json.writeValueAsString(Map.of("text", texto, "content", texto));
            HttpRequest pedido = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(corpo))
                    .build();
            int status = http.send(pedido, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 300) {
                log.warn("o webhook do alerta respondeu {}", status);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // a URL do webhook e segredo: so o tipo do erro vai para o log
            log.warn("nao consegui enviar o alerta: {}", e.getClass().getSimpleName());
        }
    }
}
