package com.rango.rastreador.redis;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Atalhos dos testes de Redis e da fila: cadastrar um usuario e montar o POST de pedido. */
public final class Api {

    public static final String PEDIDO = """
            {
              "cliente": "Maria Silva",
              "enderecoEntrega": "Rua das Flores, 123",
              "itens": [{"descricao": "Pizza Calabresa", "quantidade": 1, "precoUnitario": 54.90}]
            }""";

    public static final String OUTRO_PEDIDO = """
            {
              "cliente": "Joao Souza",
              "enderecoEntrega": "Av. Brasil, 500",
              "itens": [{"descricao": "Coca 2L", "quantidade": 2, "precoUnitario": 12.50}]
            }""";

    private Api() {
    }

    public static String token(MockMvc mockMvc, ObjectMapper json) throws Exception {
        String email = "redis+%d@teste.com".formatted(System.nanoTime());
        String resposta = mockMvc.perform(post("/api/auth/cadastro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nome":"Claudio","email":"%s","senha":"senha12345"}""".formatted(email)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(resposta).get("token").asText();
    }

    public static MockHttpServletRequestBuilder novoPedido(String token, String chave, String corpo) {
        MockHttpServletRequestBuilder req = post("/api/pedidos")
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpo);
        return chave == null ? req : req.header("Idempotency-Key", chave);
    }
}
