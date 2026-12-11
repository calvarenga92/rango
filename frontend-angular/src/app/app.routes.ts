import { Routes } from '@angular/router';
import { autenticadoGuard, visitanteGuard } from './core/auth.guard';

export const routes: Routes = [
  { path: 'entrar', canActivate: [visitanteGuard], loadComponent: () => import('./login/login.component').then((m) => m.LoginComponent) },
  { path: 'pedidos', canActivate: [autenticadoGuard], loadComponent: () => import('./pedidos/pedidos.component').then((m) => m.PedidosComponent) },
  { path: 'redis', canActivate: [autenticadoGuard], loadComponent: () => import('./redis/redis-ao-vivo.component').then((m) => m.RedisAoVivoComponent) },
  { path: '', pathMatch: 'full', redirectTo: 'pedidos' },
  { path: '**', redirectTo: 'pedidos' },
];
