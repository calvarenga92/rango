package com.rango.rastreador.pedido;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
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
import org.springframework.web.bind.annotation.RestController;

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
    @PostMapping
    public ResponseEntity<PedidoResponse> criar(@Valid @RequestBody CriarPedidoRequest request,
                                                @RequestHeader(name = "Idempotency-Key", required = false) String chave,
                                                Authentication autenticacao) {
        IdempotenciaPedidos.Resultado resultado = idempotencia.criar(autenticacao.getName(), chave, request,
                () -> pedidoService.criar(request), pedidoService::buscarPorId);
        PedidoResponse pedido = resultado.pedido();
        return ResponseEntity.created(URI.create("/api/pedidos/" + pedido.id()))
                .header("Idempotency-Replayed", String.valueOf(resultado.repetido()))
                .body(pedido);
    }

    @GetMapping
    public ResponseEntity<List<PedidoResponse>> listar() {
        return ResponseEntity.ok(pedidoService.listar());
    }

    /** X-Cache: HIT (veio do Redis), MISS (veio do banco e foi guardado) ou BYPASS (Redis fora). */
    @GetMapping("/{id}")
    public ResponseEntity<PedidoResponse> buscarPorId(@PathVariable Long id) {
        LeituraPedido leitura = pedidoService.ler(id);
        return ResponseEntity.ok().header("X-Cache", leitura.origem().name()).body(leitura.pedido());
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<PedidoResponse> atualizarStatus(
            @PathVariable Long id,
            @Valid @RequestBody AtualizarStatusRequest request,
            Authentication autenticacao) {
        return ResponseEntity.ok(pedidoService.atualizarStatus(id, request.status(), autenticacao.getName()));
    }

    /** Segura o pedido para quem chamou por alguns minutos (renova se ja for dele). */
    @PostMapping("/{id}/reserva")
    public ResponseEntity<ReservaResponse> reservar(@PathVariable Long id, Authentication autenticacao) {
        return ResponseEntity.ok(reservas.reservar(id, autenticacao.getName()));
    }

    @GetMapping("/{id}/reserva")
    public ResponseEntity<ReservaEstado> consultarReserva(@PathVariable Long id, Authentication autenticacao) {
        return ResponseEntity.ok(reservas.consultar(id, autenticacao.getName()));
    }

    @DeleteMapping("/{id}/reserva")
    public ResponseEntity<Void> liberar(@PathVariable Long id, Authentication autenticacao) {
        reservas.liberar(id, autenticacao.getName());
        return ResponseEntity.noContent().build();
    }
}
