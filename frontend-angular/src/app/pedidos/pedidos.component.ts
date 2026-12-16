import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { Subject, catchError, exhaustMap, merge, of, tap, timer } from 'rxjs';
import { mensagemDoErro } from '../core/mensagens';
import { PedidosService } from '../core/pedidos.service';
import { SessaoService } from '../core/sessao.service';
import { Pedido, StatusPedido } from '../core/tipos';
import { NovoPedidoComponent } from './novo-pedido.component';
import { ACAO_STATUS, COLUNAS, ROTULO_STATUS } from './rotulos';

/** Atualiza o quadro sozinho: outro atendente pode ter mudado um pedido. */
const INTERVALO_MS = 15_000;

@Component({
  selector: 'app-pedidos',
  imports: [CurrencyPipe, DatePipe, NovoPedidoComponent, RouterLink],
  templateUrl: './pedidos.component.html',
})
export class PedidosComponent {
  private readonly api = inject(PedidosService);
  private readonly sessao = inject(SessaoService);
  private readonly router = inject(Router);
  private readonly recarregar$ = new Subject<void>();

  readonly pedidos = signal<Pedido[]>([]);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly aviso = signal<string | null>(null);
  readonly mudando = signal<number | null>(null);
  readonly formAberto = signal(false);
  readonly totalFinalizados = signal(0);
  readonly temMaisFinalizados = signal(false);
  private paginasFinalizados = 1;

  readonly colunas = computed(() =>
    COLUNAS.map((coluna) => ({
      ...coluna,
      pedidos: this.pedidos()
        .filter((p) => coluna.status.includes(p.status))
        .sort((a, b) => b.atualizadoEm.localeCompare(a.atualizadoEm)),
    })),
  );

  readonly rotulo = ROTULO_STATUS;
  readonly acao = ACAO_STATUS;

  constructor() {
    // timer (a cada 15 s) + recarga manual no mesmo fluxo; exhaustMap ignora o tique
    // enquanto a chamada anterior não voltou (a API do Render pode levar até 1 min para acordar).
    merge(timer(0, INTERVALO_MS), this.recarregar$)
      .pipe(
        exhaustMap(() =>
          this.api.quadro(this.paginasFinalizados).pipe(
            tap((quadro) => {
              this.pedidos.set(quadro.pedidos);
              this.totalFinalizados.set(quadro.totalFinalizados);
              this.temMaisFinalizados.set(quadro.temMaisFinalizados);
              this.erro.set(null);
            }),
            catchError((e) => {
              this.erro.set(mensagemDoErro(e));
              return of(null);
            }),
          ),
        ),
        tap(() => this.carregando.set(false)),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe();
  }

  recarregar(): void {
    this.recarregar$.next();
  }

  verMaisFinalizados(): void {
    this.paginasFinalizados += 1;
    this.recarregar();
  }

  mudarStatus(pedido: Pedido, status: StatusPedido): void {
    this.mudando.set(pedido.id);
    this.aviso.set(null);
    this.api.mudarStatus(pedido, status).subscribe({
      next: (atualizado) => {
        this.pedidos.update((lista) => lista.map((p) => (p.id === atualizado.id ? atualizado : p)));
        if (status === 'ENTREGUE' || status === 'CANCELADO') this.totalFinalizados.update((n) => n + 1);
        this.mudando.set(null);
      },
      error: (e) => {
        // ex.: VERSAO_DESATUALIZADA porque outra pessoa já mudou o pedido → mostra e recarrega
        this.aviso.set(mensagemDoErro(e));
        this.mudando.set(null);
        this.recarregar();
      },
    });
  }

  pedidoCriado(pedido: Pedido): void {
    this.pedidos.update((lista) => [pedido, ...lista]);
    this.formAberto.set(false);
  }

  sair(): void {
    this.sessao.sair();
    this.router.navigate(['/entrar']);
  }

  totalItens(pedido: Pedido): number {
    return pedido.itens.reduce((soma, item) => soma + item.quantidade, 0);
  }
}
