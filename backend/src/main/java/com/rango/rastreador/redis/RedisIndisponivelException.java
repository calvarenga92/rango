package com.rango.rastreador.redis;

/** O recurso depende do Redis (ex.: reserva) e ele esta fora: a API responde 503 em vez de fingir que deu certo. */
public class RedisIndisponivelException extends RuntimeException {

    public RedisIndisponivelException() {
        super("Recurso temporariamente indisponível. Tente de novo em instantes.");
    }
}
