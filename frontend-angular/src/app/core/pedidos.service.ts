import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { environment } from '../../environments/environment';
import { chaveDoEnvio, envioConcluido } from './idempotencia';
import { NovoPedido, Pedido, StatusPedido } from './tipos';

@Injectable({ providedIn: 'root' })
export class PedidosService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/api/pedidos`;

  listar(): Observable<Pedido[]> {
    return this.http.get<Pedido[]>(this.base);
  }

  /** Reenviar o mesmo conteúdo leva a mesma Idempotency-Key: a API devolve o pedido já criado. */
  criar(pedido: NovoPedido): Observable<Pedido> {
    return this.http
      .post<Pedido>(this.base, pedido, { headers: { 'Idempotency-Key': chaveDoEnvio(pedido) } })
      .pipe(tap(() => envioConcluido()));
  }

  /** A regra de transição mora no servidor: aqui só se pede, e um 409 vira TRANSICAO_INVALIDA. */
  mudarStatus(id: number, status: StatusPedido): Observable<Pedido> {
    return this.http.patch<Pedido>(`${this.base}/${id}/status`, { status });
  }
}
