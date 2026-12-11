import { NgTemplateOutlet } from '@angular/common';
import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Subscription, concatMap, firstValueFrom, forkJoin, interval, range, takeWhile, toArray } from 'rxjs';
import { mensagemDoErro } from '../core/mensagens';
import { RedisDemoService, ReservaEstado, Resposta, Saude } from '../core/redis-demo.service';
import { NovoPedido, Pedido } from '../core/tipos';

type Tom = 'bom' | 'neutro' | 'ruim';
interface Linha { id: number; texto: string; tom: Tom }

const PEDIDO_DEMO: NovoPedido = {
  cliente: 'Demonstração do Redis',
  enderecoEntrega: 'Rua do Cache, 60',
  itens: [{ descricao: 'Pastel de queijo', quantidade: 2, precoUnitario: 9.5 }],
};

const ESTADO_REDIS: Record<Saude['redis'], { rotulo: string; texto: string; tom: Tom }> = {
  ok: { rotulo: 'Redis ligado', texto: 'A API está falando com o Redis agora.', tom: 'bom' },
  fora: {
    rotulo: 'Redis fora',
    texto: 'O Redis não respondeu e a API está seguindo sem ele por 30 s. O quadro continua funcionando.',
    tom: 'ruim',
  },
  desligado: {
    rotulo: 'Sem Redis',
    texto: 'Esta API está rodando sem Redis configurado: tudo funciona, só sem cache, limite, idempotência e reserva.',
    tom: 'neutro',
  },
};

/** Registro de um bloco: a linha mais nova em cima, no máximo 6. */
class Registro {
  private proximo = 0;
  readonly linhas = signal<Linha[]>([]);
  anotar(texto: string, tom: Tom = 'neutro'): void {
    this.proximo += 1;
    const linha = { id: this.proximo, texto, tom };
    this.linhas.update((atual) => [linha, ...atual].slice(0, 6));
  }
}

/** Os quatro usos do Redis com botões que chamam a API de verdade (a mesma do quadro). */
@Component({
  selector: 'app-redis-ao-vivo',
  imports: [RouterLink, NgTemplateOutlet],
  templateUrl: './redis-ao-vivo.component.html',
})
export class RedisAoVivoComponent implements OnInit {
  private readonly api = inject(RedisDemoService);
  private readonly destroyRef = inject(DestroyRef);

  readonly saude = signal<Saude | null>(null);
  readonly estadoRedis = ESTADO_REDIS;
  readonly pedidoId = signal<number | null>(null);
  readonly ocupado = signal<string | null>(null);

  readonly cache = new Registro();
  readonly limite = new Registro();
  readonly idempotencia = new Registro();
  readonly reservas = new Registro();

  readonly medidor = signal<{ total: number; sobra: number } | null>(null);
  readonly reserva = signal<ReservaEstado | null>(null);
  private contagem?: Subscription;

  ngOnInit(): void {
    this.atualizarSaude();
    // Um pedido de verdade para ler e reservar: o primeiro do quadro.
    this.api.listar().pipe(takeUntilDestroyed(this.destroyRef)).subscribe((r) => this.pedidoId.set(r.dados?.[0]?.id ?? null));
  }

  private atualizarSaude(): void {
    this.api.saude().pipe(takeUntilDestroyed(this.destroyRef)).subscribe((r) => r.dados && this.saude.set(r.dados));
  }

  private erro(r: Resposta<unknown>): string {
    return mensagemDoErro(r.erro);
  }

  // 1. cache

  async ler(): Promise<void> {
    const id = this.pedidoId();
    if (id === null) return;
    this.ocupado.set('cache');
    const r = await firstValueFrom(this.api.ler(id));
    const origem = r.cabecalho('X-Cache');
    if (r.erro) this.cache.anotar(this.erro(r), 'ruim');
    else if (origem === 'HIT') this.cache.anotar(`HIT em ${r.ms} ms: veio do Redis, o banco nem foi consultado.`, 'bom');
    else if (origem === 'MISS') this.cache.anotar(`MISS em ${r.ms} ms: veio do banco e ficou guardado no Redis por 60 s.`);
    else this.cache.anotar(`BYPASS em ${r.ms} ms: sem Redis agora, a leitura foi direto ao banco.`, 'ruim');
    this.ocupado.set(null);
    this.atualizarSaude();
  }

  // 2. limite de requisições

  async gastar(): Promise<void> {
    this.ocupado.set('limite');
    // concatMap: uma de cada vez, para o medidor descer requisição a requisição
    const respostas = await firstValueFrom(
      range(0, 10).pipe(
        concatMap(() => this.api.listar()),
        takeWhile((r) => {
          const total = Number(r.cabecalho('X-RateLimit-Limit'));
          if (total) this.medidor.set({ total, sobra: Number(r.cabecalho('X-RateLimit-Remaining')) });
          return r.status !== 429;
        }, true),
        toArray(),
      ),
    );
    const ultima = respostas[respostas.length - 1];
    const medidor = this.medidor();
    if (ultima.status === 429) this.limite.anotar(`429: limite estourado. ${this.erro(ultima)}`, 'ruim');
    else if (ultima.cabecalho('X-RateLimit-Limit') && medidor)
      this.limite.anotar(`10 requisições feitas. Sobram ${medidor.sobra} de ${medidor.total} neste minuto.`);
    else this.limite.anotar('10 requisições feitas, sem contagem: o Redis está fora e o limite foi desligado.', 'ruim');
    this.ocupado.set(null);
  }

  usado(): number {
    const m = this.medidor();
    return m ? Math.round((1 - m.sobra / m.total) * 100) : 0;
  }

  // 3. idempotência

  private descrever(rotulo: string, r: Resposta<Pedido>): void {
    if (r.status === 201) {
      const repetido = r.cabecalho('Idempotency-Replayed') === 'true';
      this.idempotencia.anotar(
        repetido
          ? `${rotulo}: devolveu o pedido #${r.dados?.id} que já existia (Idempotency-Replayed: true).`
          : `${rotulo}: criou o pedido #${r.dados?.id}.`,
        repetido ? 'bom' : 'neutro',
      );
    } else {
      this.idempotencia.anotar(`${rotulo}: ${r.status}, ${this.erro(r)}`, r.status === 409 ? 'bom' : 'ruim');
    }
  }

  async reenviar(): Promise<void> {
    this.ocupado.set('idempotencia');
    const chave = crypto.randomUUID();
    this.descrever('1º envio', await firstValueFrom(this.api.criar(PEDIDO_DEMO, chave)));
    const reenvio = await firstValueFrom(this.api.criar(PEDIDO_DEMO, chave));
    this.descrever('Reenvio, mesma chave', reenvio);
    if (reenvio.status === 201 && reenvio.cabecalho('Idempotency-Replayed') !== 'true') {
      this.idempotencia.anotar('Sem Redis não há onde lembrar a chave: o reenvio virou outro pedido.', 'ruim');
    }
    this.ocupado.set(null);
  }

  async cliqueDuplo(): Promise<void> {
    this.ocupado.set('idempotencia');
    const chave = crypto.randomUUID();
    const [a, b] = await firstValueFrom(forkJoin([this.api.criar(PEDIDO_DEMO, chave), this.api.criar(PEDIDO_DEMO, chave)]));
    this.descrever('Clique A', a);
    this.descrever('Clique B', b);
    this.ocupado.set(null);
  }

  async outroConteudo(): Promise<void> {
    this.ocupado.set('idempotencia');
    const chave = crypto.randomUUID();
    this.descrever('1º envio', await firstValueFrom(this.api.criar(PEDIDO_DEMO, chave)));
    this.descrever(
      'Mesma chave, outro conteúdo',
      await firstValueFrom(this.api.criar({ ...PEDIDO_DEMO, cliente: 'Outro cliente' }, chave)),
    );
    this.ocupado.set(null);
  }

  // 4. reserva com prazo

  private async consultarReserva(): Promise<void> {
    const id = this.pedidoId();
    if (id === null) return;
    const r = await firstValueFrom(this.api.reserva(id));
    if (r.dados) this.reserva.set(r.dados);
    // Enquanto há reserva, pergunta ao Redis quanto falta (é o PTTL da chave, não um relógio da tela).
    if (r.dados?.reservado && !this.contagem) {
      this.contagem = interval(1000)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(() => void this.consultarReserva());
    } else if (!r.dados?.reservado) {
      this.contagem?.unsubscribe();
      this.contagem = undefined;
    }
  }

  async reservar(): Promise<void> {
    const id = this.pedidoId();
    if (id === null) return;
    this.ocupado.set('reserva');
    const r = await firstValueFrom(this.api.reservar(id));
    if (r.status === 200) this.reservas.anotar(`Pedido #${id} reservado por 2 min. A chave some sozinha quando o TTL zerar.`, 'bom');
    else this.reservas.anotar(`${r.status}: ${this.erro(r)}`, 'ruim');
    await this.consultarReserva();
    this.ocupado.set(null);
  }

  async liberar(): Promise<void> {
    const id = this.pedidoId();
    if (id === null) return;
    this.ocupado.set('reserva');
    const r = await firstValueFrom(this.api.liberar(id));
    if (r.status === 204) this.reservas.anotar('Reserva liberada: a chave foi apagada antes do prazo.');
    else this.reservas.anotar(`${r.status}: ${this.erro(r)}`, 'ruim');
    await this.consultarReserva();
    this.ocupado.set(null);
  }
}
