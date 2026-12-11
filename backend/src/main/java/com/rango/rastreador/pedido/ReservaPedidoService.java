package com.rango.rastreador.pedido;

import com.rango.rastreador.redis.RedisSeguro;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * Reserva com prazo, como assento bloqueado: uma pessoa segura o pedido para mudar o status
 * e a reserva expira sozinha (TTL no Redis), sem job de limpeza nem tabela de travas.
 *
 * <p>Os passos que leem e escrevem juntos rodam em script Lua (atomico): sem isso, duas pessoas
 * poderiam ver "livre" ao mesmo tempo e as duas reservarem.
 */
@Service
public class ReservaPedidoService {

    /** Livre ou ja e meu: (re)marca com prazo. De outro: devolve quanto falta. */
    private static final DefaultRedisScript<List> RESERVAR = new DefaultRedisScript<>("""
            local dono = redis.call('GET', KEYS[1])
            if (not dono) or dono == ARGV[1] then
              redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
              return {1, tonumber(ARGV[2])}
            end
            return {0, redis.call('PTTL', KEYS[1])}
            """, List.class);

    /** So o dono apaga (compare-and-delete). 1 = liberou ou ja estava livre; 0 = de outro. */
    private static final DefaultRedisScript<List> LIBERAR = new DefaultRedisScript<>("""
            local dono = redis.call('GET', KEYS[1])
            if (not dono) then return {1, 0} end
            if dono == ARGV[1] then redis.call('DEL', KEYS[1]) return {1, 0} end
            return {0, redis.call('PTTL', KEYS[1])}
            """, List.class);

    /** 1 = reservado por outra pessoa (com o que falta do prazo); 0 = livre ou meu. */
    // Dono e tempo restante lidos juntos: entre um GET e um PTTL separados a chave pode expirar
    private static final DefaultRedisScript<List> CONSULTAR = new DefaultRedisScript<>("""
            local dono = redis.call('GET', KEYS[1])
            if not dono then return {0, '', 0} end
            return {1, dono, redis.call('PTTL', KEYS[1])}
            """, List.class);

    private static final DefaultRedisScript<List> RESERVADO_POR_OUTRO = new DefaultRedisScript<>("""
            local dono = redis.call('GET', KEYS[1])
            if dono and dono ~= ARGV[1] then return {1, redis.call('PTTL', KEYS[1])} end
            return {0, 0}
            """, List.class);

    private final RedisSeguro redis;
    private final PedidoRepository pedidoRepository;
    private final Duration ttl;
    private final Clock relogio;

    @Autowired
    public ReservaPedidoService(RedisSeguro redis, PedidoRepository pedidoRepository,
                                @Value("${app.reserva.ttl-segundos:120}") long ttlSegundos) {
        this(redis, pedidoRepository, Duration.ofSeconds(ttlSegundos), Clock.systemUTC());
    }

    ReservaPedidoService(RedisSeguro redis, PedidoRepository pedidoRepository, Duration ttl, Clock relogio) {
        this.redis = redis;
        this.pedidoRepository = pedidoRepository;
        this.ttl = ttl;
        this.relogio = relogio;
    }

    /** Reserva (ou renova) o pedido para o usuario. Redis fora → 503, nunca "reservado" de mentira. */
    public ReservaResponse reservar(Long id, String usuario) {
        if (!pedidoRepository.existsById(id)) {
            throw new PedidoNaoEncontradoException(id);
        }
        List<?> r = redis.exigir("reserva:reservar",
                t -> t.execute(RESERVAR, List.of(chave(id)), usuario, String.valueOf(ttl.toMillis())));
        if (((Number) r.get(0)).longValue() == 0) {
            throw reservadoPorOutro(id, r);
        }
        return new ReservaResponse(id, Instant.now(relogio).plus(ttl));
    }

    /** Estado da reserva para a tela: de quem e, e quantos segundos o TTL ainda da. Redis fora → 503. */
    public ReservaEstado consultar(Long id, String usuario) {
        if (!pedidoRepository.existsById(id)) {
            throw new PedidoNaoEncontradoException(id);
        }
        List<?> r = redis.exigir("reserva:consultar", t -> t.execute(CONSULTAR, List.of(chave(id))));
        if (((Number) r.get(0)).longValue() == 0) {
            return new ReservaEstado(id, false, false, 0);
        }
        return new ReservaEstado(id, true, usuario.equals(String.valueOf(r.get(1))),
                segundos(((Number) r.get(2)).longValue()));
    }

    /** Libera a reserva se for do usuario. Reserva de outra pessoa → 409. */
    public void liberar(Long id, String usuario) {
        List<?> r = redis.exigir("reserva:liberar",
                t -> t.execute(LIBERAR, List.of(chave(id)), usuario));
        if (((Number) r.get(0)).longValue() == 0) {
            throw reservadoPorOutro(id, r);
        }
    }

    /**
     * Antes de mudar o status: reservado por outra pessoa → 409 PEDIDO_RESERVADO.
     * Sem reserva, ou Redis fora, a mudanca segue (a reserva e combinado entre a equipe,
     * a regra de transicao continua no banco).
     */
    void verificarPodeAlterar(Long id, String usuario) {
        // a excecao sai FORA do tentar(): la dentro ela seria lida como falha do Redis
        redis.tentar("reserva:verificar", t -> t.execute(RESERVADO_POR_OUTRO, List.of(chave(id)), usuario))
                .filter(r -> ((Number) r.get(0)).longValue() == 1)
                .ifPresent(r -> {
                    throw new PedidoReservadoException(id, segundos(((Number) r.get(1)).longValue()));
                });
    }

    /** Depois de mudar o status, a reserva do proprio usuario sai sozinha. */
    void liberarSeDono(Long id, String usuario) {
        redis.tentar("reserva:liberar-apos-status",
                t -> t.execute(LIBERAR, List.of(chave(id)), usuario));
    }

    private static String chave(Long id) {
        return "reserva:pedido:" + id;
    }

    private static PedidoReservadoException reservadoPorOutro(Long id, List<?> r) {
        return new PedidoReservadoException(id, segundos(((Number) r.get(1)).longValue()));
    }

    private static long segundos(long ms) {
        return Math.max((ms + 999) / 1000, 1);
    }
}
