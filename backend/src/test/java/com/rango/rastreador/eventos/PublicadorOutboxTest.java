package com.rango.rastreador.eventos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class PublicadorOutboxTest {

    private final EventoOutboxRepository repositorio = mock(EventoOutboxRepository.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final PublicadorOutbox publicador = new PublicadorOutbox(repositorio, rabbit);

    @BeforeEach
    void doisPendentes() {
        List<EventoOutbox> pendentes = List.of(evento(1L), evento(2L));
        when(repositorio.findTop20ByPublicadoEmIsNullOrderByIdAsc()).thenReturn(pendentes);
    }

    private static EventoOutbox evento(Long id) {
        EventoOutbox e = new EventoOutbox("evento-" + id, "{}", Instant.now());
        ReflectionTestUtils.setField(e, "id", id);
        return e;
    }

    private void filaResponde(boolean aceita) {
        doAnswer(chamada -> {
            CorrelationData dados = chamada.getArgument(3);
            dados.getFuture().complete(new CorrelationData.Confirm(aceita, aceita ? null : "sem espaco"));
            return null;
        }).when(rabbit).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    @Test
    @DisplayName("marca como publicado so depois da confirmacao da fila")
    void confirmado() {
        filaResponde(true);
        publicador.publicarPendentes();
        verify(repositorio).marcarPublicado(eq(1L), any());
        verify(repositorio).marcarPublicado(eq(2L), any());
        assertThat(publicador.fora()).isFalse();
    }

    @Test
    @DisplayName("fila recusou: nada e marcado e o segundo evento nao passa na frente do primeiro")
    void recusado() {
        filaResponde(false);
        publicador.publicarPendentes();
        verify(repositorio, never()).marcarPublicado(any(), any());
        verify(rabbit, times(1)).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        assertThat(publicador.fora()).isTrue();
    }

    @Test
    @DisplayName("fila fora e depois de volta: os mesmos eventos saem na rodada seguinte")
    void voltou() {
        doThrow(new AmqpConnectException(new ConnectException("recusada")))
                .when(rabbit).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        publicador.publicarPendentes();
        verify(repositorio, never()).marcarPublicado(any(), any());

        filaResponde(true);
        publicador.publicarPendentes();
        verify(repositorio).marcarPublicado(eq(1L), any());
        verify(repositorio).marcarPublicado(eq(2L), any());
        assertThat(publicador.fora()).isFalse();
    }
}
