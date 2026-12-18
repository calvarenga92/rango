import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, finalize, map, of, shareReplay, tap, throwError } from 'rxjs';
import { environment } from '../../environments/environment';
import { ErroApi } from './erro-api';
import { Credenciais, TokenResponse } from './tipos';

const CHAVE_TOKEN = 'rango-angular.token';
const CHAVE_REFRESH = 'rango-angular.refresh';

/** Conta de visitante criada pela API ao ligar (DadosDemonstracao no backend). */
export const CONTA_DEMO: Credenciais = { email: 'teste', senha: '123456' };

interface Par {
  token: string | null;
  refresh: string | null;
}

@Injectable({ providedIn: 'root' })
export class SessaoService {
  private readonly http = inject(HttpClient);
  private readonly par = signal<Par>(ler({ token: null, refresh: null }));
  private renovacao: Observable<string> | null = null;

  readonly token = computed(() => this.par().token);
  readonly autenticado = computed(() => this.token() !== null);

  entrar(credenciais: Credenciais): Observable<TokenResponse> {
    return this.pedir('login', credenciais).pipe(tap((resposta) => this.guardar(resposta)));
  }

  cadastrar(credenciais: Credenciais): Observable<TokenResponse> {
    return this.pedir('cadastro', credenciais).pipe(tap((resposta) => this.guardar(resposta)));
  }

  /**
   * Devolve um token que ainda vale, no lugar do recusado. Várias chamadas recusadas juntas esperam a mesma
   * renovação. O localStorage é dividido entre as abas: se outra já renovou, usa o par dela.
   */
  renovar(recusado: string): Observable<string> {
    const salvo = ler(this.par());
    if (salvo.token && salvo.token !== recusado) {
      this.par.set(salvo);
      return of(salvo.token);
    }
    if (!salvo.refresh) return throwError(() => new ErroApi(401, 'SESSAO_EXPIRADA', 'Sua sessão expirou.'));
    this.par.set(salvo);
    this.renovacao ??= this.pedir('renovar', { refreshToken: salvo.refresh }).pipe(
      // quem clicou em Sair no meio da renovação continua fora
      tap((resposta) => this.par().refresh === salvo.refresh && this.guardar(resposta)),
      map((resposta) => resposta.token),
      finalize(() => (this.renovacao = null)),
      shareReplay(1),
    );
    return this.renovacao;
  }

  /** Encerra também no servidor. A tela não espera: sem rede, o refresh token vence sozinho. */
  sair(): void {
    const refreshToken = this.par().refresh;
    this.limpar();
    if (refreshToken) {
      this.http.post(`${environment.apiUrl}/api/auth/sair`, { refreshToken }).subscribe({ error: () => {} });
    }
  }

  /** Só deste lado: usado quando o servidor já recusou a sessão. */
  limpar(): void {
    this.par.set({ token: null, refresh: null });
    try {
      localStorage.removeItem(CHAVE_TOKEN);
      localStorage.removeItem(CHAVE_REFRESH);
    } catch {
      /* armazenamento indisponível: a sessão some ao fechar a aba */
    }
  }

  private pedir(rota: 'login' | 'cadastro' | 'renovar', corpo: unknown): Observable<TokenResponse> {
    return this.http.post<TokenResponse>(`${environment.apiUrl}/api/auth/${rota}`, corpo);
  }

  private guardar(resposta: TokenResponse): void {
    this.par.set({ token: resposta.token, refresh: resposta.refreshToken });
    try {
      localStorage.setItem(CHAVE_TOKEN, resposta.token);
      localStorage.setItem(CHAVE_REFRESH, resposta.refreshToken);
    } catch {
      /* idem */
    }
  }
}

function ler(semArmazenamento: Par): Par {
  try {
    return { token: localStorage.getItem(CHAVE_TOKEN), refresh: localStorage.getItem(CHAVE_REFRESH) };
  } catch {
    return semArmazenamento;
  }
}
