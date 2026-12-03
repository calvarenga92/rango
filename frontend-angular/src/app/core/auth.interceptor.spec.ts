import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { environment } from '../../environments/environment';
import { authInterceptor } from './auth.interceptor';
import { ErroApi } from './erro-api';
import { SessaoService } from './sessao.service';

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let sessao: SessaoService;
  const url = `${environment.apiUrl}/api/pedidos`;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    sessao = TestBed.inject(SessaoService);
  });

  afterEach(() => backend.verify());

  function logar() {
    sessao.entrar({ email: 'teste', senha: '123456' }).subscribe();
    backend.expectOne(`${environment.apiUrl}/api/auth/login`).flush({ token: 'abc', tipo: 'Bearer', expiraEmSegundos: 7200 });
  }

  it('põe o Bearer token nas chamadas à API', () => {
    logar();
    http.get(url).subscribe();
    expect(backend.expectOne(url).request.headers.get('Authorization')).toBe('Bearer abc');
  });

  it('não manda token para outro domínio', () => {
    logar();
    http.get('https://exemplo.com/x').subscribe();
    expect(backend.expectOne('https://exemplo.com/x').request.headers.has('Authorization')).toBeFalse();
  });

  it('converte a falha no contrato de erro (codigo + detalhes)', () => {
    let erro: unknown;
    http.post(url, {}).subscribe({ error: (e) => (erro = e) });
    backend.expectOne(url).flush(
      { codigo: 'DADOS_INVALIDOS', mensagem: 'Verifique', momento: '', detalhes: ['Cliente é obrigatório'] },
      { status: 400, statusText: 'Bad Request' },
    );
    expect(erro).toBeInstanceOf(ErroApi);
    expect((erro as ErroApi).codigo).toBe('DADOS_INVALIDOS');
    expect((erro as ErroApi).detalhes).toEqual(['Cliente é obrigatório']);
  });

  it('sem resposta do servidor vira SEM_CONEXAO', () => {
    let erro: ErroApi | undefined;
    http.get(url).subscribe({ error: (e) => (erro = e) });
    backend.expectOne(url).error(new ProgressEvent('error'));
    expect(erro?.codigo).toBe('SEM_CONEXAO');
  });

  it('401 com sessão aberta: sai e volta para o login', () => {
    logar();
    const navegar = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    http.get(url).subscribe({ error: () => {} });
    backend.expectOne(url).flush({ codigo: 'NAO_AUTENTICADO', mensagem: '', momento: '' }, { status: 401, statusText: '' });
    expect(sessao.autenticado()).toBeFalse();
    expect(navegar).toHaveBeenCalledWith(['/entrar'], { queryParams: { motivo: 'expirou' } });
  });
});
