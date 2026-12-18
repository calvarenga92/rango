package com.rango.rastreador.usuario;

public class SessaoExpiradaException extends RuntimeException {

    public SessaoExpiradaException() {
        super("Sua sessão expirou. Entre novamente");
    }
}
