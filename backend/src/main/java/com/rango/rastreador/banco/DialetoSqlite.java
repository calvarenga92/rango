package com.rango.rastreador.banco;

import java.sql.Types;
import org.hibernate.community.dialect.SQLiteDialect;

/**
 * No SQLite, INTEGER e BIGINT sao o mesmo tipo (inteiro de ate 64 bits), e o id gerado sozinho precisa se
 * chamar "integer". Sem isto, o validate recusaria todo id Long, que o Hibernate espera como bigint.
 */
public class DialetoSqlite extends SQLiteDialect {

    @Override
    public boolean equivalentTypes(int tipo1, int tipo2) {
        return inteiro(tipo1) && inteiro(tipo2) || super.equivalentTypes(tipo1, tipo2);
    }

    private static boolean inteiro(int tipo) {
        return tipo == Types.INTEGER || tipo == Types.BIGINT;
    }
}
