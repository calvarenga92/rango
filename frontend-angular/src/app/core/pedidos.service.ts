import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { NovoPedido, Pedido, StatusPedido } from './tipos';

@Injectable({ providedIn: 'root' })
export class PedidosService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/api/pedidos`;

  listar(): Observable<Pedido[]> {
    return this.http.get<Pedido[]>(this.base);
  }

  criar(pedido: NovoPedido): Observable<Pedido> {
    return this.http.post<Pedido>(this.base, pedido);
  }

  /** A regra de transição mora no servidor: aqui só se pede, e um 409 vira TRANSICAO_INVALIDA. */
  mudarStatus(id: number, status: StatusPedido): Observable<Pedido> {
    return this.http.patch<Pedido>(`${this.base}/${id}/status`, { status });
  }
}
