import { TestBed } from '@angular/core/testing';
import { Router, UrlTree, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { autenticadoGuard } from './auth.guard';
import { SessaoService } from './sessao.service';

describe('autenticadoGuard', () => {
  const rodar = () => TestBed.runInInjectionContext(() => autenticadoGuard({} as never, {} as never));

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient()] });
  });

  it('sem token manda para /entrar', () => {
    const resultado = rodar() as UrlTree;
    expect(TestBed.inject(Router).serializeUrl(resultado)).toBe('/entrar');
  });

  it('com token deixa passar', () => {
    localStorage.setItem('rango-angular.token', 'abc');
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient()] });
    expect(TestBed.inject(SessaoService).autenticado()).toBeTrue();
    expect(rodar()).toBeTrue();
  });
});
