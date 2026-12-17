package com.rango.rastreador.comum;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;

/** rastreio: o mesmo codigo das linhas de log desta requisicao (ver RastreioFilter). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String codigo, String mensagem, Instant momento, List<String> detalhes, String rastreio) {

    public static ApiError de(String codigo, String mensagem) {
        return de(codigo, mensagem, null);
    }

    public static ApiError de(String codigo, String mensagem, List<String> detalhes) {
        return new ApiError(codigo, mensagem, Instant.now(), detalhes, MDC.get(RastreioFilter.RASTREIO));
    }
}
