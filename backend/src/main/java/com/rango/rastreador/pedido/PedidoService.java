package com.rango.rastreador.pedido;

import com.rango.rastreador.eventos.Outbox;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Duas gravacoes ao mesmo tempo podem travar uma a outra (no SQLite, SQLITE_BUSY). Quem perde comeca
 * a transacao de novo: le o pedido ja atualizado e a regra decide, em vez de devolver 500.
 * Vale tambem para o lock otimista (@Version), que chega aqui como ConcurrencyFailureException.
 */
@Service
public class PedidoService {

    /** O id desempata pedidos criados no mesmo instante: sem ele, um pedido poderia repetir ou sumir entre paginas. */
    private static final Sort MAIS_NOVOS = Sort.by(Sort.Direction.DESC, "criadoEm", "id");

    private final PedidoRepository pedidoRepository;
    private final PedidoCache cache;
    private final ReservaPedidoService reservas;
    private final Outbox outbox;

    public PedidoService(PedidoRepository pedidoRepository, PedidoCache cache, ReservaPedidoService reservas,
                         Outbox outbox) {
        this.pedidoRepository = pedidoRepository;
        this.cache = cache;
        this.reservas = reservas;
        this.outbox = outbox;
    }

    @Retryable(retryFor = ConcurrencyFailureException.class, maxAttempts = 8,
            backoff = @Backoff(delay = 20, maxDelay = 300, multiplier = 2, random = true))
    @Transactional
    public PedidoResponse criar(CriarPedidoRequest request) {
        Pedido pedido = new Pedido(request.cliente(), request.enderecoEntrega());

        request.itens().forEach(item -> pedido.adicionarItem(
                new ItemPedido(item.descricao(), item.quantidade(), item.precoUnitario())));

        PedidoResponse criado = PedidoResponse.de(pedidoRepository.save(pedido));
        outbox.registrar(criado.id(), criado.status());
        return criado;
    }

    /** Pagina dos mais novos para os mais antigos. Sem status, entram todos. */
    @Transactional(readOnly = true)
    public PaginaPedidos listar(Collection<StatusPedido> status, int pagina, int tamanho) {
        Collection<StatusPedido> filtro = status == null || status.isEmpty()
                ? EnumSet.allOf(StatusPedido.class) : status;
        Page<Long> ids = pedidoRepository.buscarIds(filtro, PageRequest.of(pagina, tamanho, MAIS_NOVOS));
        List<PedidoResponse> pedidos = ids.isEmpty() ? List.of()
                : pedidoRepository.buscarComItens(ids.getContent()).stream().map(PedidoResponse::de).toList();
        return new PaginaPedidos(pedidos, ids.getTotalElements(), ids.hasNext());
    }

    /** Cache-aside: Redis primeiro; faltou, vai ao banco e guarda por 60 s. */
    public PedidoResponse buscarPorId(Long id) {
        return ler(id).pedido();
    }

    /**
     * Le o pedido dizendo de onde ele veio: HIT (Redis), MISS (banco, e agora guardado no Redis)
     * ou BYPASS (Redis fora ou desligado: banco, sem cache). Vai no cabecalho X-Cache.
     */
    public LeituraPedido ler(Long id) {
        boolean comCache = cache.disponivel();
        return cache.buscar(id)
                .map(p -> new LeituraPedido(p, LeituraPedido.Origem.HIT))
                .orElseGet(() -> {
                    PedidoResponse pedido = pedidoRepository.buscarPorIdComItens(id)
                            .map(PedidoResponse::de)
                            .orElseThrow(() -> new PedidoNaoEncontradoException(id));
                    cache.guardar(pedido);
                    return new LeituraPedido(pedido, comCache ? LeituraPedido.Origem.MISS : LeituraPedido.Origem.BYPASS);
                });
    }

    @Retryable(retryFor = ConcurrencyFailureException.class, maxAttempts = 8,
            backoff = @Backoff(delay = 20, maxDelay = 300, multiplier = 2, random = true))
    @Transactional
    public PedidoResponse atualizarStatus(Long id, StatusPedido novoStatus) {
        return atualizarStatus(id, novoStatus, null, null);
    }

    /**
     * Muda o status respeitando a reserva: pedido reservado por outra pessoa → 409 PEDIDO_RESERVADO.
     * O cache so e apagado DEPOIS do commit: apagar antes deixaria uma leitura concorrente
     * regravar o status velho no cache enquanto a transacao ainda nao terminou.
     *
     * <p>Com If-Match, so muda se o pedido ainda estiver na versao que a pessoa viu; senao, 412.
     * A conferencia fica dentro da transacao: se alguem gravar entre a leitura e o UPDATE, o @Version
     * recusa, a transacao recomeca e a conferencia roda de novo, ja com a versao nova.
     */
    @Retryable(retryFor = ConcurrencyFailureException.class, maxAttempts = 8,
            backoff = @Backoff(delay = 20, maxDelay = 300, multiplier = 2, random = true))
    @Transactional
    public PedidoResponse atualizarStatus(Long id, StatusPedido novoStatus, String usuario, String ifMatch) {
        if (usuario != null) {
            reservas.verificarPodeAlterar(id, usuario);
        }
        Pedido pedido = pedidoRepository.buscarPorIdComItens(id)
                .orElseThrow(() -> new PedidoNaoEncontradoException(id));

        if (ifMatch != null && !confere(ifMatch, pedido)) {
            throw new VersaoDesatualizadaException(id);
        }
        pedido.alterarStatus(novoStatus);
        PedidoResponse atualizado = PedidoResponse.de(pedidoRepository.saveAndFlush(pedido));
        outbox.registrar(id, atualizado.status());

        depoisDoCommit(() -> {
            cache.remover(id);
            if (usuario != null) {
                reservas.liberarSeDono(id, usuario);
            }
        });
        return atualizado;
    }

    /**
     * If-Match aceita "*" (qualquer versao) ou uma lista de ETags separadas por virgula. O W/ na frente e ignorado:
     * um proxy que comprime a resposta troca "3" por W/"3", e a versao continua sendo a mesma.
     */
    private static boolean confere(String ifMatch, Pedido pedido) {
        String atual = "\"" + pedido.getVersao() + "\"";
        return Arrays.stream(ifMatch.split(",")).map(e -> e.trim().replaceFirst("^W/", "")).anyMatch(e -> e.equals("*") || e.equals(atual));
    }

    private static void depoisDoCommit(Runnable acao) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            acao.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                acao.run();
            }
        });
    }
}
