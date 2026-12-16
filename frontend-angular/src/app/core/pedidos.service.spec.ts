import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PedidosService, Quadro } from './pedidos.service';
import { Pedido } from './tipos';

const pedido = (id: number, versao = 0) => ({ id, versao }) as Pedido;

describe('PedidosService', () => {
  let api: PedidosService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(PedidosService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const responder = (status: string, pagina: number, pedidos: Pedido[], headers: Record<string, string> = {}) =>
    http
      .expectOne((r) => r.params.getAll('status')!.includes(status) && r.params.get('pagina') === String(pagina))
      .flush(pedidos, { headers });

  it('segue as páginas dos pedidos em andamento e não repete quem apareceu duas vezes', () => {
    let quadro: Quadro | undefined;
    api.quadro(1).subscribe((q) => (quadro = q));
    responder('RECEBIDO', 0, [pedido(3), pedido(2)], { Link: '</api/pedidos?pagina=1>; rel="next"' });
    responder('ENTREGUE', 0, [pedido(2, 1)], { 'X-Total-Count': '45', Link: '<x>; rel="next"' });
    responder('RECEBIDO', 1, [pedido(1)]);
    expect(quadro?.pedidos.map((p) => [p.id, p.versao])).toEqual([[3, 0], [2, 1], [1, 0]]);
    expect(quadro?.totalFinalizados).toBe(45);
    expect(quadro?.temMaisFinalizados).toBeTrue();
  });

  it('muda o status mandando a versão que a tela mostrava', () => {
    api.mudarStatus(pedido(7, 3), 'EM_PREPARO').subscribe();
    const chamada = http.expectOne((r) => r.method === 'PATCH');
    expect(chamada.request.headers.get('If-Match')).toBe('"3"');
    chamada.flush(pedido(7, 4));
  });
});
