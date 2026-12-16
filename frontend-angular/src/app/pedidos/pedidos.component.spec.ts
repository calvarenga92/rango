import { provideHttpClient } from '@angular/common/http';
import { ComponentFixture, TestBed, fakeAsync, tick, discardPeriodicTasks } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { ErroApi } from '../core/erro-api';
import { PedidosService, Quadro } from '../core/pedidos.service';
import { Pedido } from '../core/tipos';
import { PedidosComponent } from './pedidos.component';

function pedido(parcial: Partial<Pedido>): Pedido {
  return {
    id: 1, cliente: 'Ana', enderecoEntrega: 'Rua A, 1', status: 'RECEBIDO', transicoesDisponiveis: ['EM_PREPARO', 'CANCELADO'],
    itens: [{ id: 1, descricao: 'X-burger', quantidade: 2, precoUnitario: 20, subtotal: 40 }],
    valorTotal: 40, criadoEm: '2026-12-02T20:00:00Z', atualizadoEm: '2026-12-02T20:00:00Z', versao: 0, ...parcial,
  };
}

function quadro(pedidos: Pedido[], parcial: Partial<Quadro> = {}): Quadro {
  return { pedidos, totalFinalizados: 0, temMaisFinalizados: false, ...parcial };
}

describe('PedidosComponent', () => {
  let fixture: ComponentFixture<PedidosComponent>;
  let api: jasmine.SpyObj<PedidosService>;

  beforeEach(() => {
    api = jasmine.createSpyObj<PedidosService>('PedidosService', ['quadro', 'criar', 'mudarStatus']);
    TestBed.configureTestingModule({
      imports: [PedidosComponent],
      providers: [provideRouter([]), provideHttpClient(), { provide: PedidosService, useValue: api }],
    });
  });

  it('distribui os pedidos nas colunas pelo status (entregue e cancelado juntos em Finalizados)', fakeAsync(() => {
    api.quadro.and.returnValue(of(quadro([
      pedido({ id: 1 }),
      pedido({ id: 2, status: 'EM_PREPARO' }),
      pedido({ id: 3, status: 'ENTREGUE', transicoesDisponiveis: [] }),
      pedido({ id: 4, status: 'CANCELADO', transicoesDisponiveis: [] }),
    ])));
    fixture = TestBed.createComponent(PedidosComponent);
    fixture.detectChanges();
    tick();
    const contagem = fixture.componentInstance.colunas().map((c) => c.pedidos.length);
    expect(contagem).toEqual([1, 1, 0, 2]);
    discardPeriodicTasks();
  }));

  it('só oferece os botões que o backend mandou em transicoesDisponiveis', fakeAsync(() => {
    api.quadro.and.returnValue(of(quadro([pedido({})])));
    fixture = TestBed.createComponent(PedidosComponent);
    fixture.detectChanges();
    tick();
    fixture.detectChanges();
    const botoes = [...fixture.nativeElement.querySelectorAll('.pedido__acoes button')].map((b: HTMLElement) => b.textContent?.trim());
    expect(botoes).toEqual(['Iniciar preparo', 'Cancelar']);
    discardPeriodicTasks();
  }));

  it('TRANSICAO_INVALIDA: mostra o aviso pelo código e recarrega o quadro', fakeAsync(() => {
    api.quadro.and.returnValue(of(quadro([pedido({})])));
    api.mudarStatus.and.returnValue(throwError(() => new ErroApi(409, 'TRANSICAO_INVALIDA', 'texto do servidor')));
    fixture = TestBed.createComponent(PedidosComponent);
    fixture.detectChanges();
    tick();
    fixture.componentInstance.mudarStatus(pedido({}), 'EM_PREPARO');
    tick();
    expect(fixture.componentInstance.aviso()).toBe('Esse pedido não pode ir para esse status.');
    expect(api.quadro).toHaveBeenCalledTimes(2);
    discardPeriodicTasks();
  }));

  it('atualiza o card com o pedido que o servidor devolve', fakeAsync(() => {
    api.quadro.and.returnValue(of(quadro([pedido({})])));
    api.mudarStatus.and.returnValue(of(pedido({ status: 'EM_PREPARO', transicoesDisponiveis: ['SAIU_PARA_ENTREGA', 'CANCELADO'] })));
    fixture = TestBed.createComponent(PedidosComponent);
    fixture.detectChanges();
    tick();
    fixture.componentInstance.mudarStatus(pedido({}), 'EM_PREPARO');
    expect(fixture.componentInstance.colunas()[1].pedidos.map((p) => p.id)).toEqual([1]);
    discardPeriodicTasks();
  }));

  it('Finalizados mostra o total da API, e "Ver mais" pede mais uma página', fakeAsync(() => {
    api.quadro.and.returnValue(of(quadro([pedido({ status: 'ENTREGUE' })], { totalFinalizados: 45, temMaisFinalizados: true })));
    fixture = TestBed.createComponent(PedidosComponent);
    fixture.detectChanges();
    tick();
    fixture.detectChanges();
    const coluna: HTMLElement = fixture.nativeElement.querySelector('[data-status="finalizados"]');
    expect(coluna.querySelector('.contagem')?.textContent).toBe('45');
    coluna.querySelector<HTMLButtonElement>(':scope > button')?.click();
    tick();
    expect(api.quadro.calls.allArgs()).toEqual([[1], [2]]);
    discardPeriodicTasks();
  }));
});
