import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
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
  const auth = `${environment.apiUrl}/api/auth`;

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
    backend.expectOne(`${auth}/login`).flush(par('abc', 'r1'));
  }

  function par(token: string, refreshToken: string) {
    return { token, tipo: 'Bearer', expiraEmSegundos: 900, refreshToken, refreshExpiraEmSegundos: 604800 };
  }

  function recusar(pedido: TestRequest, codigo = 'NAO_AUTENTICADO', status = 401) {
    pedido.flush({ codigo, mensagem: '', momento: '' }, { status, statusText: 'Erro' });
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

  it('token vencido: renova uma vez só e repete as chamadas que falharam', () => {
    logar();
    const respostas: unknown[] = [];
    http.get(url).subscribe((r) => respostas.push(r));
    http.get(`${url}/1`).subscribe((r) => respostas.push(r));
    recusar(backend.expectOne(url));
    recusar(backend.expectOne(`${url}/1`));

    const renovar = backend.expectOne(`${auth}/renovar`);
    expect(renovar.request.body).toEqual({ refreshToken: 'r1' });
    expect(renovar.request.headers.has('Authorization')).toBeFalse();
    renovar.flush(par('novo', 'r2'));

    for (const destino of [url, `${url}/1`]) {
      const repetida = backend.expectOne(destino);
      expect(repetida.request.headers.get('Authorization')).toBe('Bearer novo');
      repetida.flush('ok');
    }
    expect(respostas).toEqual(['ok', 'ok']);
  });

  it('outra aba já renovou: usa o par dela, sem gastar o refresh token antigo', () => {
    logar();
    http.get(url).subscribe();
    localStorage.setItem('rango-angular.token', 'da-outra-aba');
    localStorage.setItem('rango-angular.refresh', 'r2');
    recusar(backend.expectOne(url));
    backend.expectNone(`${auth}/renovar`);
    expect(backend.expectOne(url).request.headers.get('Authorization')).toBe('Bearer da-outra-aba');
  });

  it('sessão encerrada no servidor: sai e volta para o login', () => {
    logar();
    const navegar = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    http.get(url).subscribe({ error: () => {} });
    recusar(backend.expectOne(url));
    recusar(backend.expectOne(`${auth}/renovar`), 'SESSAO_EXPIRADA');
    expect(sessao.autenticado()).toBeFalse();
    expect(localStorage.getItem('rango-angular.refresh')).toBeNull();
    expect(navegar).toHaveBeenCalledWith(['/entrar'], { queryParams: { motivo: 'expirou' } });
  });

  it('renovação que falha por servidor ocupado não desloga', () => {
    logar();
    let erro: ErroApi | undefined;
    http.get(url).subscribe({ error: (e) => (erro = e) });
    recusar(backend.expectOne(url));
    recusar(backend.expectOne(`${auth}/renovar`), 'SERVICO_OCUPADO', 503);
    expect(erro?.codigo).toBe('SERVICO_OCUPADO');
    expect(sessao.autenticado()).toBeTrue();
  });

  it('sair avisa o servidor e vale mesmo no meio de uma renovação', () => {
    logar();
    http.get(url).subscribe({ error: () => {} });
    recusar(backend.expectOne(url));
    const renovar = backend.expectOne(`${auth}/renovar`);

    sessao.sair();
    const saida = backend.expectOne(`${auth}/sair`);
    expect(saida.request.body).toEqual({ refreshToken: 'r1' });
    saida.flush(null);
    renovar.flush(par('novo', 'r2'));
    backend.expectOne(url).flush([]);

    expect(sessao.autenticado()).toBeFalse();
    expect(localStorage.getItem('rango-angular.token')).toBeNull();
  });
});
