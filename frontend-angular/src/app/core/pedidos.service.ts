import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { EMPTY, Observable, expand, forkJoin, map, reduce, tap } from 'rxjs';
import { environment } from '../../environments/environment';
import { chaveDoEnvio, envioConcluido } from './idempotencia';
import { NovoPedido, Pedido, StatusPedido } from './tipos';

const EM_ANDAMENTO: StatusPedido[] = ['RECEBIDO', 'EM_PREPARO', 'SAIU_PARA_ENTREGA'];
const FINAIS: StatusPedido[] = ['ENTREGUE', 'CANCELADO'];
const FINALIZADOS_POR_VEZ = 20;

interface Pagina {
  numero: number;
  pedidos: Pedido[];
  total: number;
  temProxima: boolean;
}

export interface Quadro {
  pedidos: Pedido[];
  totalFinalizados: number;
  temMaisFinalizados: boolean;
}

@Injectable({ providedIn: 'root' })
export class PedidosService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/api/pedidos`;

  /**
   * Em andamento vem inteiro, seguindo as páginas: pedido antigo não pode sumir do quadro.
   * Finalizados só crescem, então vêm as primeiras páginas.
   */
  quadro(paginasFinalizados: number): Observable<Quadro> {
    const finais = Array.from({ length: paginasFinalizados }, (_, i) => this.pagina(FINAIS, i, FINALIZADOS_POR_VEZ));
    return forkJoin({ emAndamento: this.todos(EM_ANDAMENTO), finais: forkJoin(finais) }).pipe(
      map(({ emAndamento, finais }) => {
        const ultima = finais[finais.length - 1];
        return {
          pedidos: juntar(emAndamento, ...finais.map((p) => p.pedidos)),
          totalFinalizados: ultima.total,
          temMaisFinalizados: ultima.temProxima,
        };
      }),
    );
  }

  private todos(status: StatusPedido[]): Observable<Pedido[]> {
    return this.pagina(status, 0, 100).pipe(
      expand((p) => (p.temProxima ? this.pagina(status, p.numero + 1, 100) : EMPTY)),
      reduce((lista, p) => [...lista, ...p.pedidos], [] as Pedido[]),
    );
  }

  private pagina(status: StatusPedido[], numero: number, tamanho: number): Observable<Pagina> {
    const params = new HttpParams({ fromObject: { status, pagina: numero, tamanho } });
    return this.http.get<Pedido[]>(this.base, { params, observe: 'response' }).pipe(
      map((r) => ({
        numero,
        pedidos: r.body ?? [],
        total: Number(r.headers.get('X-Total-Count') ?? r.body?.length ?? 0),
        temProxima: r.headers.get('Link')?.includes('rel="next"') ?? false,
      })),
    );
  }

  /** Reenviar o mesmo conteúdo leva a mesma Idempotency-Key: a API devolve o pedido já criado. */
  criar(pedido: NovoPedido): Observable<Pedido> {
    return this.http
      .post<Pedido>(this.base, pedido, { headers: { 'Idempotency-Key': chaveDoEnvio(pedido) } })
      .pipe(tap(() => envioConcluido()));
  }

  /** A regra de transição mora no servidor: aqui só se pede, e um 409 vira TRANSICAO_INVALIDA. */
  mudarStatus(pedido: Pedido, status: StatusPedido): Observable<Pedido> {
    return this.http.patch<Pedido>(`${this.base}/${pedido.id}/status`, { status }, {
      headers: pedido.versao === undefined ? {} : { 'If-Match': `"${pedido.versao}"` },
    });
  }
}

/** Um pedido pode mudar de página ou de status entre duas chamadas: fica uma vez só, na versão mais nova. */
function juntar(...listas: Pedido[][]): Pedido[] {
  const porId = new Map<number, Pedido>();
  for (const pedido of listas.flat()) {
    const outro = porId.get(pedido.id);
    if (!outro || pedido.versao >= outro.versao) porId.set(pedido.id, pedido);
  }
  return [...porId.values()];
}
