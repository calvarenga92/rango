import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { environment } from '../../environments/environment';
import { ErroApi } from './erro-api';
import { SessaoService } from './sessao.service';

/**
 * Toda chamada à API: põe o Bearer token e devolve a falha já como ErroApi.
 * 401 em rota protegida = sessão expirou → limpa a sessão e volta para o login.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const sessao = inject(SessaoService);
  const router = inject(Router);
  const token = sessao.token();

  const daApi = req.url.startsWith(environment.apiUrl);
  const pedido = daApi && token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;

  return next(pedido).pipe(
    catchError((resposta: unknown) => {
      if (!(resposta instanceof HttpErrorResponse)) return throwError(() => resposta);
      const erro = ErroApi.de(resposta);
      if (erro.codigo === 'NAO_AUTENTICADO' && token) {
        sessao.sair();
        router.navigate(['/entrar'], { queryParams: { motivo: 'expirou' } });
      }
      return throwError(() => erro);
    }),
  );
};
