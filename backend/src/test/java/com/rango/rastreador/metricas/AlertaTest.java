package com.rango.rastreador.metricas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rango.rastreador.eventos.EventoOutboxRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AlertaTest {

    private final ContadorRequisicoes contador = new ContadorRequisicoes(500);
    private final EventoOutboxRepository outbox = mock(EventoOutboxRepository.class);
    private final AvisoExterno aviso = mock(AvisoExterno.class);
    private final Alerta alerta = novo("");

    private Alerta novo(String filaUrl) {
        return new Alerta(contador, outbox, aviso, 0.01, 0.05, 20, filaUrl);
    }

    private void chamadas(int quantas, boolean erro, long ms) {
        for (int i = 0; i < quantas; i++) {
            contador.registrar(erro, ms);
        }
    }

    @Test
    @DisplayName("erro acima de 1% avisa uma vez so, e avisa de novo quando sai da janela de 5 minutos")
    void erros() {
        chamadas(97, false, 10);
        chamadas(3, true, 10);
        for (int minuto = 1; minuto <= 5; minuto++) {
            alerta.avaliar();
            assertThat(alerta.ativos()).as("minuto %d", minuto).containsExactly("erros");
        }
        verify(aviso, times(1)).enviar(contains("de erro 5xx em 100"));

        alerta.avaliar();
        assertThat(alerta.ativos()).isEmpty();
        verify(aviso, times(1)).enviar(contains("normalizou"));
    }

    @Test
    @DisplayName("exatamente no limite nao avisa")
    void noLimite() {
        chamadas(94, false, 10);
        chamadas(1, true, 10);
        chamadas(5, false, 501);
        alerta.avaliar();
        assertThat(alerta.ativos()).isEmpty();
        verifyNoInteractions(aviso);
    }

    @Test
    @DisplayName("mais de 5% acima da meta avisa lentidao")
    void lentidao() {
        chamadas(94, false, 10);
        chamadas(6, false, 501);
        alerta.avaliar();
        assertThat(alerta.ativos()).containsExactly("lentidao");
    }

    @Test
    @DisplayName("pouco movimento nao vira alerta")
    void poucoMovimento() {
        chamadas(19, true, 900);
        alerta.avaliar();
        assertThat(alerta.ativos()).isEmpty();
    }

    @Test
    @DisplayName("evento parado na outbox avisa so quando a fila esta configurada")
    void filaParada() {
        when(outbox.existsByPublicadoEmIsNullAndCriadoEmBefore(any())).thenReturn(true);
        alerta.avaliar();
        assertThat(alerta.ativos()).isEmpty();

        Alerta comFila = novo("amqp://fila");
        comFila.avaliar();
        assertThat(comFila.ativos()).containsExactly("fila");
    }
}
