import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { SessaoService } from './sessao.service';

/** Só entra no quadro quem tem token; quem não tem vai para o login. */
export const autenticadoGuard: CanActivateFn = () =>
  inject(SessaoService).autenticado() || inject(Router).createUrlTree(['/entrar']);

/** Quem já está logado não vê o login de novo. */
export const visitanteGuard: CanActivateFn = () =>
  !inject(SessaoService).autenticado() || inject(Router).createUrlTree(['/pedidos']);
