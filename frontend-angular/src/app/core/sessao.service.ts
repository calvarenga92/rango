import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { environment } from '../../environments/environment';
import { Credenciais, TokenResponse } from './tipos';

const CHAVE = 'rango-angular.token';

/** Conta de visitante criada pela API ao ligar (DadosDemonstracao no backend). */
export const CONTA_DEMO: Credenciais = { email: 'teste', senha: '123456' };

@Injectable({ providedIn: 'root' })
export class SessaoService {
  private readonly http = inject(HttpClient);
  private readonly _token = signal<string | null>(ler());

  readonly token = this._token.asReadonly();
  readonly autenticado = computed(() => this._token() !== null);

  entrar(credenciais: Credenciais): Observable<TokenResponse> {
    return this.http
      .post<TokenResponse>(`${environment.apiUrl}/api/auth/login`, credenciais)
      .pipe(tap((resposta) => this.guardar(resposta.token)));
  }

  cadastrar(credenciais: Credenciais): Observable<TokenResponse> {
    return this.http
      .post<TokenResponse>(`${environment.apiUrl}/api/auth/cadastro`, credenciais)
      .pipe(tap((resposta) => this.guardar(resposta.token)));
  }

  sair(): void {
    this._token.set(null);
    try {
      localStorage.removeItem(CHAVE);
    } catch {
      /* armazenamento indisponível: a sessão some ao fechar a aba */
    }
  }

  private guardar(token: string): void {
    this._token.set(token);
    try {
      localStorage.setItem(CHAVE, token);
    } catch {
      /* idem */
    }
  }
}

function ler(): string | null {
  try {
    return localStorage.getItem(CHAVE);
  } catch {
    return null;
  }
}
