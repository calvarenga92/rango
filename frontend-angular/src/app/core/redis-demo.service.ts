import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { environment } from '../../environments/environment';
import { ErroApi } from './erro-api';
import { NovoPedido, Pedido } from './tipos';

/** Resposta como ela veio: status, cabeçalhos e tempo. A página "Redis ao vivo" mostra justamente isso. */
export interface Resposta<T> {
  status: number;
  dados: T | null;
  cabecalho: (nome: string) => string | null;
  ms: number;
  erro: ErroApi | null;
}

export interface Saude {
  status: string;
  redis: 'ok' | 'fora' | 'desligado';
  cachePedidos?: { acertos: number; faltas: number };
}

export interface ReservaEstado {
  pedidoId: number;
  reservado: boolean;
  suaReserva: boolean;
  segundosRestantes: number;
}

@Injectable({ providedIn: 'root' })
export class RedisDemoService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/api`;

  saude(): Observable<Resposta<Saude>> {
    return this.medir(this.http.get<Saude>(`${this.base}/saude`, { observe: 'response' }));
  }

  listar(): Observable<Resposta<Pedido[]>> {
    return this.medir(this.http.get<Pedido[]>(`${this.base}/pedidos`, { observe: 'response' }));
  }

  ler(id: number): Observable<Resposta<Pedido>> {
    return this.medir(this.http.get<Pedido>(`${this.base}/pedidos/${id}`, { observe: 'response' }));
  }

  criar(pedido: NovoPedido, chave: string): Observable<Resposta<Pedido>> {
    return this.medir(
      this.http.post<Pedido>(`${this.base}/pedidos`, pedido, { observe: 'response', headers: { 'Idempotency-Key': chave } }),
    );
  }

  reserva(id: number): Observable<Resposta<ReservaEstado>> {
    return this.medir(this.http.get<ReservaEstado>(`${this.base}/pedidos/${id}/reserva`, { observe: 'response' }));
  }

  reservar(id: number): Observable<Resposta<unknown>> {
    return this.medir(this.http.post(`${this.base}/pedidos/${id}/reserva`, null, { observe: 'response' }));
  }

  liberar(id: number): Observable<Resposta<unknown>> {
    return this.medir(this.http.delete(`${this.base}/pedidos/${id}/reserva`, { observe: 'response' }));
  }

  /** Nunca falha: erro também é resposta a mostrar (o interceptor já traduziu para ErroApi). */
  private medir<T>(chamada: Observable<HttpResponse<T>>): Observable<Resposta<T>> {
    const inicio = performance.now();
    const ms = () => Math.round(performance.now() - inicio);
    return chamada.pipe(
      map((r) => ({ status: r.status, dados: r.body, cabecalho: (n: string) => r.headers.get(n), ms: ms(), erro: null })),
      catchError((erro: unknown) => {
        const e = erro instanceof ErroApi ? erro : new ErroApi(0, 'SEM_CONEXAO', 'Não foi possível falar com o servidor.');
        return of({ status: e.status, dados: null, cabecalho: () => null, ms: ms(), erro: e });
      }),
    );
  }
}
