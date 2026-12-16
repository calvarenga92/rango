package com.rango.rastreador.pedido;

import com.rango.rastreador.comum.Erros;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@Tag(name = "Pedidos")
@RestController
@RequestMapping("/api/pedidos")
public class PedidoController {

    private final PedidoService pedidoService;
    private final IdempotenciaPedidos idempotencia;
    private final ReservaPedidoService reservas;

    public PedidoController(PedidoService pedidoService, IdempotenciaPedidos idempotencia,
                            ReservaPedidoService reservas) {
        this.pedidoService = pedidoService;
        this.idempotencia = idempotencia;
        this.reservas = reservas;
    }

    /** Com Idempotency-Key, reenviar devolve o mesmo pedido (cabecalho Idempotency-Replayed: true). */
    @Operation(summary = "Cria um pedido",
            description = "Com Idempotency-Key, reenviar o mesmo conteúdo devolve o mesmo pedido em vez de criar outro.")
    @Erros({400, 409, 422})
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping
    public ResponseEntity<PedidoResponse> criar(@Valid @RequestBody CriarPedidoRequest request,
                                                @RequestHeader(name = "Idempotency-Key", required = false) String chave,
                                                Authentication autenticacao) {
        IdempotenciaPedidos.Resultado resultado = idempotencia.criar(autenticacao.getName(), chave, request,
                () -> pedidoService.criar(request), pedidoService::buscarPorId);
        PedidoResponse pedido = resultado.pedido();
        return ResponseEntity.created(URI.create("/api/pedidos/" + pedido.id()))
                .header("Idempotency-Replayed", String.valueOf(resultado.repetido()))
                .eTag(pedido.etag())
                .body(pedido);
    }

    /** O corpo e a lista; X-Total-Count traz o total do filtro e Link (rel="next") a proxima pagina, se houver. */
    @Operation(summary = "Lista os pedidos, do mais novo para o mais antigo",
            description = "O total vem em X-Total-Count e a próxima página em Link (rel=\"next\").")
    @Erros(400)
    @GetMapping
    public ResponseEntity<List<PedidoResponse>> listar(
            @Parameter(description = "Um ou mais status. Vazio = todos.")
            @RequestParam(required = false) List<StatusPedido> status,
            @RequestParam(defaultValue = "0")
            @Min(value = 0, message = "pagina começa em 0")
            @Max(value = 100_000, message = "pagina vai até 100000") int pagina,
            @RequestParam(defaultValue = "100")
            @Min(value = 1, message = "tamanho vai de 1 a 100")
            @Max(value = 100, message = "tamanho vai de 1 a 100") int tamanho) {
        PaginaPedidos resultado = pedidoService.listar(status, pagina, tamanho);
        ResponseEntity.BodyBuilder resposta = ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(resultado.total()));
        if (resultado.temProxima()) {
            UriComponentsBuilder proxima = UriComponentsBuilder.fromPath("/api/pedidos")
                    .queryParam("pagina", pagina + 1).queryParam("tamanho", tamanho);
            if (status != null && !status.isEmpty()) {
                proxima.queryParam("status", status.toArray());
            }
            resposta.header(HttpHeaders.LINK, "<%s>; rel=\"next\"".formatted(proxima.toUriString()));
        }
        return resposta.body(resultado.pedidos());
    }

    /** X-Cache: HIT (veio do Redis), MISS (veio do banco e foi guardado) ou BYPASS (Redis fora). */
    @Operation(summary = "Busca um pedido",
            description = "X-Cache diz de onde veio. ETag é a versão: mande em If-None-Match (304 se não mudou) ou em If-Match ao alterar.")
    @Erros({400, 404})
    @GetMapping("/{id}")
    public ResponseEntity<PedidoResponse> buscarPorId(@PathVariable Long id) {
        LeituraPedido leitura = pedidoService.ler(id);
        return ResponseEntity.ok().header("X-Cache", leitura.origem().name())
                .eTag(leitura.pedido().etag()).body(leitura.pedido());
    }

    /** If-Match opcional com o ETag lido: se o pedido mudou desde entao, 412 em vez de gravar por cima. */
    @Operation(summary = "Muda o status",
            description = "As mudanças possíveis agora vêm em transicoesDisponiveis. Com If-Match, só muda se a versão for a mesma.")
    @Erros({400, 404, 409, 412, 503})
    @PatchMapping("/{id}/status")
    public ResponseEntity<PedidoResponse> atualizarStatus(
            @PathVariable Long id,
            @Valid @RequestBody AtualizarStatusRequest request,
            @Parameter(description = "ETag lido antes, com as aspas. Ex.: \"3\"")
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            Authentication autenticacao) {
        PedidoResponse pedido = pedidoService.atualizarStatus(id, request.status(), autenticacao.getName(), ifMatch);
        return ResponseEntity.ok().eTag(pedido.etag()).body(pedido);
    }

    /** Segura o pedido para quem chamou por alguns minutos (renova se ja for dele). */
    @Operation(summary = "Reserva o pedido por 2 minutos para quem chamou")
    @Erros({400, 404, 409, 503})
    @PostMapping("/{id}/reserva")
    public ResponseEntity<ReservaResponse> reservar(@PathVariable Long id, Authentication autenticacao) {
        return ResponseEntity.ok(reservas.reservar(id, autenticacao.getName()));
    }

    @Operation(summary = "Mostra de quem é a reserva e quanto falta")
    @Erros({400, 404, 503})
    @GetMapping("/{id}/reserva")
    public ResponseEntity<ReservaEstado> consultarReserva(@PathVariable Long id, Authentication autenticacao) {
        return ResponseEntity.ok(reservas.consultar(id, autenticacao.getName()));
    }

    @Operation(summary = "Libera a reserva (só o dono)")
    @Erros({400, 409, 503})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/{id}/reserva")
    public ResponseEntity<Void> liberar(@PathVariable Long id, Authentication autenticacao) {
        reservas.liberar(id, autenticacao.getName());
        return ResponseEntity.noContent().build();
    }
}
