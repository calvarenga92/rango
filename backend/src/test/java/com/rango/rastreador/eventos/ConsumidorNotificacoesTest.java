package com.rango.rastreador.eventos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rango.rastreador.comum.RastreioFilter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;

/** O consumidor roda em outra thread: o codigo da requisicao chega pelo evento. */
class ConsumidorNotificacoesTest {

    private final NotificacaoService notificacoes = mock(NotificacaoService.class);
    private final ConsumidorNotificacoes consumidor =
            new ConsumidorNotificacoes(notificacoes, new ObjectMapper().registerModule(new JavaTimeModule()));
    private final List<String> vistos = new ArrayList<>();

    @Test
    @DisplayName("processa com o codigo do evento, e o evento antigo, sem codigo, nao herda o anterior")
    void codigoDoEvento() throws Exception {
        servico(null);
        consumidor.receber(mensagem(",\"rastreio\":\"a1b2c3d4e5f6\""));
        consumidor.receber(mensagem(""));
        assertThat(vistos).containsExactly("a1b2c3d4e5f6", null);
    }

    @Test
    @DisplayName("falhou: a excecao segue para a nova tentativa e a thread fica limpa")
    void falha() {
        servico(new IllegalStateException("banco fora"));
        assertThatThrownBy(() -> consumidor.receber(mensagem(",\"rastreio\":\"a1b2c3d4e5f6\"")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(MDC.get(RastreioFilter.RASTREIO)).isNull();
    }

    private void servico(RuntimeException erro) {
        doAnswer(chamada -> {
            vistos.add(MDC.get(RastreioFilter.RASTREIO));
            if (erro != null) {
                throw erro;
            }
            return null;
        }).when(notificacoes).registrar(any());
    }

    private static Message mensagem(String extra) {
        String corpo = "{\"eventoId\":\"e1\",\"pedidoId\":1,\"status\":\"RECEBIDO\",\"ocorridoEm\":\"2026-12-16T20:00:00Z\"%s}"
                .formatted(extra);
        return MessageBuilder.withBody(corpo.getBytes(StandardCharsets.UTF_8)).build();
    }
}
