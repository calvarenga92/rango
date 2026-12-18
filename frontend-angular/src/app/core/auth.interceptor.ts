import { HttpErrorResponse, HttpEvent, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, catchError, switchMap, throwError } from 'rxjs';
import { environment } from '../../environments/environment';
import { ErroApi } from './erro-api';
import { SessaoService } from './sessao.service';

/**
 * Toda chamada à API: põe o Bearer token e devolve a falha já como ErroApi.
 * Token recusado → renova e repete a chamada uma vez. Só volta para o login se a sessão acabou de verdade:
 * renovação que falha por rede ou servidor ocupado não desloga ninguém.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const sessao = inject(SessaoService);
  const router = inject(Router);
  const daApi = req.url.startsWith(environment.apiUrl);
  const token = daApi && !req.url.startsWith(`${environment.apiUrl}/api/auth/`) ? sessao.token() : null;

  const enviar = (credencial: string | null): Observable<HttpEvent<unknown>> =>
    next(comToken(req, credencial)).pipe(
      catchError((falha: unknown) => throwError(() => (falha instanceof HttpErrorResponse ? ErroApi.de(falha) : falha))),
    );

  const voltarAoLogin = (erro: ErroApi) => {
    sessao.limpar();
    router.navigate(['/entrar'], { queryParams: { motivo: 'expirou' } });
    return throwError(() => erro);
  };

  return enviar(token).pipe(
    catchError((erro: unknown) => {
      if (!token || !recusado(erro)) return throwError(() => erro);
      return sessao.renovar(token).pipe(
        catchError((falha: unknown) =>
          falha instanceof ErroApi && falha.status === 401 ? voltarAoLogin(erro) : throwError(() => falha),
        ),
        switchMap((novo) => enviar(novo)),
      );
    }),
  );
};

function recusado(erro: unknown): erro is ErroApi {
  return erro instanceof ErroApi && erro.codigo === 'NAO_AUTENTICADO';
}

function comToken(req: HttpRequest<unknown>, token: string | null): HttpRequest<unknown> {
  return token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
}
