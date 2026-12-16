package com.rango.rastreador.comum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Erros que a rota pode devolver, todos no formato ApiError. So documenta (ver OpenApiConfig). */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Erros {

    int[] value();
}
