package com.rango.rastreador.seguranca;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class LimiteRequisicoesFilterTest {

    @Test
    @DisplayName("atras do proxy vale o ULTIMO IP do X-Forwarded-For (o comeco pode ser forjado)")
    void ultimoIpDoProxy() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Forwarded-For", "1.2.3.4, 200.100.50.25");

        assertThat(LimiteRequisicoesFilter.ipDoCliente(request)).isEqualTo("200.100.50.25");
    }

    @Test
    @DisplayName("sem proxy vale o IP da conexao")
    void semProxy() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");

        assertThat(LimiteRequisicoesFilter.ipDoCliente(request)).isEqualTo("10.0.0.1");
    }
}
