import { useCallback, useEffect, useRef, useState } from 'react';
import { ErroApi, requisitarDetalhado, type RespostaDetalhada } from '../api/client';
import { mensagemDoErro } from '../api/mensagens';
import type { CorpoErro, NovoPedido, Pedido } from '../api/tipos';
import { useAuth } from '../auth/contexto';
import { AlternarTema } from '../componentes/AlternarTema';
import { Icone } from '../componentes/Icone';
import { Marca } from '../componentes/Marca';

// Tudo aqui chama a API de verdade (a mesma do quadro) e mostra o que o Redis fez.

interface Saude {
  status: string;
  redis: 'ok' | 'fora' | 'desligado';
  cachePedidos?: { acertos: number; faltas: number };
}

interface ReservaEstado {
  pedidoId: number;
  reservado: boolean;
  suaReserva: boolean;
  segundosRestantes: number;
}

interface Linha {
  id: number;
  texto: string;
  tom: 'bom' | 'neutro' | 'ruim';
}

const PEDIDO_DEMO: NovoPedido = {
  cliente: 'Demonstração do Redis',
  enderecoEntrega: 'Rua do Cache, 60',
  itens: [{ descricao: 'Pastel de queijo', quantidade: 2, precoUnitario: 9.5 }],
};

const ESTADO_REDIS: Record<Saude['redis'], { rotulo: string; texto: string; tom: Linha['tom'] }> = {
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

function erroDe(r: RespostaDetalhada<unknown>): string {
  if (r.status === 0) return 'Sem conexão com o servidor.';
  return mensagemDoErro(new ErroApi(r.status, (r.dados ?? {}) as Partial<CorpoErro>));
}

/** Lista de resultados de um bloco: a linha mais nova em cima, no máximo 6. */
function useRegistro() {
  const [linhas, setLinhas] = useState<Linha[]>([]);
  const proximo = useRef(0);
  const anotar = useCallback((texto: string, tom: Linha['tom'] = 'neutro') => {
    proximo.current += 1;
    const id = proximo.current;
    setLinhas((atual) => [{ id, texto, tom }, ...atual].slice(0, 6));
  }, []);
  return { linhas, anotar };
}

function Registro({ linhas }: { linhas: Linha[] }) {
  if (linhas.length === 0) return null;
  return (
    <ol className="redis-registro" aria-live="polite">
      {linhas.map((l) => (
        <li key={l.id} className={`redis-registro__linha redis-registro__linha--${l.tom}`}>
          {l.texto}
        </li>
      ))}
    </ol>
  );
}

export function RedisAoVivoPage() {
  const { token, sair } = useAuth();
  const [saude, setSaude] = useState<Saude | null>(null);
  const [pedidoId, setPedidoId] = useState<number | null>(null);

  const atualizarSaude = useCallback(async () => {
    const r = await requisitarDetalhado<Saude>('/api/saude');
    if (r.dados) setSaude(r.dados);
  }, []);

  // Um pedido de verdade para ler e reservar: o primeiro do quadro.
  useEffect(() => {
    void atualizarSaude();
    void requisitarDetalhado<Pedido[]>('/api/pedidos', { token }).then((r) => {
      if (r.status === 401) sair();
      const primeiro = r.dados?.[0];
      if (primeiro) setPedidoId(primeiro.id);
    });
  }, [token, sair, atualizarSaude]);

  const estado = saude ? ESTADO_REDIS[saude.redis] : null;

  return (
    <div className="app-pedidos">
      <header className="topo">
        <Marca />
        <div className="topo__acoes">
          <AlternarTema />
          <a className="botao botao--secundario" href="#">
            <Icone nome="comanda" />
            <span className="some-no-celular">Voltar ao quadro</span>
          </a>
        </div>
      </header>

      <main className="quadro-pagina redis-pagina">
        <div className="quadro-titulo">
          <div>
            <span className="quadro-titulo__selo">Por dentro da API</span>
            <h1>Redis ao vivo</h1>
            <p className="apoio">
              Os quatro usos do Redis nesta API, rodando de verdade. Cada botão chama o servidor em produção e mostra o
              que o Redis fez.
            </p>
          </div>
          {estado && saude && (
            <div className={`redis-estado redis-estado--${estado.tom}`}>
              <strong>{estado.rotulo}</strong>
              <span>{estado.texto}</span>
              {saude.cachePedidos && saude.redis !== 'desligado' && (
                <small>
                  Desde que o servidor ligou: {saude.cachePedidos.acertos} leituras vieram do Redis,{' '}
                  {saude.cachePedidos.faltas} foram ao banco.
                </small>
              )}
            </div>
          )}
        </div>

        <section className="cartao redis-principio">
          <h2>A regra que vale para os quatro</h2>
          <p>
            O Redis é <b>acelerador e proteção, não fonte da verdade</b>. O pedido mora no banco. Por isso, se o Redis
            cair, a API não pode cair junto: todo acesso a ele passa por uma classe só, com <b>timeout de 300 ms</b> por
            comando e um <b>disjuntor</b> simples. Depois de uma falha, a API fica 30 s sem tentar, para não pagar o
            timeout em toda requisição. Cada bloco abaixo diz o que acontece nesse caso.
          </p>
        </section>

        <div className="redis-grade">
          <BlocoCache token={token} pedidoId={pedidoId} aoTerminar={atualizarSaude} />
          <BlocoLimite token={token} />
          <BlocoIdempotencia token={token} />
          <BlocoReserva token={token} pedidoId={pedidoId} />
        </div>
      </main>
    </div>
  );
}

interface PropsBloco {
  token: string | null;
}

function BlocoCache({ token, pedidoId, aoTerminar }: PropsBloco & { pedidoId: number | null; aoTerminar: () => void }) {
  const { linhas, anotar } = useRegistro();
  const [ocupado, setOcupado] = useState(false);

  async function ler() {
    if (pedidoId === null) return;
    setOcupado(true);
    const r = await requisitarDetalhado<Pedido>(`/api/pedidos/${pedidoId}`, { token });
    const origem = r.cabecalhos.get('X-Cache');
    if (r.status !== 200) anotar(erroDe(r), 'ruim');
    else if (origem === 'HIT') anotar(`HIT em ${r.ms} ms: veio do Redis, o banco nem foi consultado.`, 'bom');
    else if (origem === 'MISS') anotar(`MISS em ${r.ms} ms: veio do banco e ficou guardado no Redis por 60 s.`, 'neutro');
    else anotar(`BYPASS em ${r.ms} ms: sem Redis agora, a leitura foi direto ao banco.`, 'ruim');
    setOcupado(false);
    aoTerminar();
  }

  return (
    <section className="cartao redis-bloco">
      <span className="redis-bloco__numero">1</span>
      <h2>Cache do pedido</h2>
      <p>
        Quem acompanha uma entrega fica atualizando a tela, e o pedido muda pouco. A leitura usa <b>cache-aside</b>:
        procura no Redis; se não acha, lê do banco e guarda lá por 60 s. A resposta traz o cabeçalho{' '}
        <code>X-Cache</code> dizendo de onde veio.
      </p>
      <p>
        Quando o status muda, a chave é apagada <b>depois do commit</b>. Se fosse apagada antes, uma leitura no meio da
        transação poderia regravar o status velho no cache.
      </p>
      <button type="button" className="botao" onClick={ler} disabled={ocupado || pedidoId === null}>
        Ler o pedido {pedidoId !== null ? `#${pedidoId}` : ''}
      </button>
      <p className="redis-dica">Clique duas vezes: a primeira costuma ser MISS e a segunda HIT.</p>
      <Registro linhas={linhas} />
      <p className="redis-se-cair">
        <b>Se o Redis cair:</b> a leitura vai direto ao banco (BYPASS). Fica mais lenta, nunca errada.
      </p>
    </section>
  );
}

function BlocoLimite({ token }: PropsBloco) {
  const { linhas, anotar } = useRegistro();
  const [ocupado, setOcupado] = useState(false);
  const [limite, setLimite] = useState<{ total: number; sobra: number } | null>(null);

  async function gastar() {
    setOcupado(true);
    for (let i = 0; i < 10; i += 1) {
      const r = await requisitarDetalhado('/api/pedidos', { token });
      const total = Number(r.cabecalhos.get('X-RateLimit-Limit'));
      const sobra = Number(r.cabecalhos.get('X-RateLimit-Remaining'));
      if (total) setLimite({ total, sobra });
      if (r.status === 429) {
        anotar(`429: limite estourado. Tente de novo em ${r.cabecalhos.get('Retry-After') ?? '?'} s.`, 'ruim');
        break;
      }
      if (i === 9) {
        anotar(
          total
            ? `10 requisições feitas. Sobram ${sobra} de ${total} neste minuto.`
            : '10 requisições feitas, sem contagem: o Redis está fora e o limite foi desligado.',
          total ? 'neutro' : 'ruim',
        );
      }
    }
    setOcupado(false);
  }

  const usado = limite ? 1 - limite.sobra / limite.total : 0;

  return (
    <section className="cartao redis-bloco">
      <span className="redis-bloco__numero">2</span>
      <h2>Limite de requisições</h2>
      <p>
        Janela de um minuto contada num <b>script Lua</b>, que soma e põe o prazo na chave de uma vez só: não existe
        contador que nasça sem validade. Logado, conta <b>por usuário</b> (120 por minuto), então trocar de IP não fura o
        limite. Sem login, conta <b>por IP</b> (30 por minuto), o que segura tentativa de senha em massa.
      </p>
      <p>
        O IP vem do <b>último</b> valor do <code>X-Forwarded-For</code>, que é quem o proxy do Render viu. O começo desse
        cabeçalho o próprio cliente pode forjar.
      </p>
      <button type="button" className="botao" onClick={gastar} disabled={ocupado}>
        Fazer 10 requisições
      </button>
      {limite && (
        <div className="redis-medidor" role="meter" aria-valuemin={0} aria-valuemax={limite.total} aria-valuenow={limite.total - limite.sobra} aria-label="Limite usado neste minuto">
          <div className="redis-medidor__barra" style={{ width: `${Math.round(usado * 100)}%` }} />
          <span>
            {limite.total - limite.sobra} de {limite.total} usadas neste minuto
          </span>
        </div>
      )}
      <Registro linhas={linhas} />
      <p className="redis-se-cair">
        <b>Se o Redis cair:</b> a requisição passa sem contar. Melhor atender sem limite do que derrubar todo mundo.
      </p>
    </section>
  );
}

function BlocoIdempotencia({ token }: PropsBloco) {
  const { linhas, anotar } = useRegistro();
  const [ocupado, setOcupado] = useState(false);

  function enviar(chave: string, corpo: NovoPedido = PEDIDO_DEMO) {
    return requisitarDetalhado<Pedido>('/api/pedidos', {
      metodo: 'POST',
      corpo,
      token,
      cabecalhos: { 'Idempotency-Key': chave },
    });
  }

  function descrever(rotulo: string, r: RespostaDetalhada<Pedido>) {
    if (r.status === 201) {
      const repetido = r.cabecalhos.get('Idempotency-Replayed') === 'true';
      anotar(
        repetido
          ? `${rotulo}: devolveu o pedido #${r.dados?.id} que já existia (Idempotency-Replayed: true).`
          : `${rotulo}: criou o pedido #${r.dados?.id}.`,
        repetido ? 'bom' : 'neutro',
      );
    } else {
      anotar(`${rotulo}: ${r.status}, ${erroDe(r)}`, r.status === 409 ? 'bom' : 'ruim');
    }
  }

  async function reenviar() {
    setOcupado(true);
    const chave = crypto.randomUUID();
    descrever('1º envio', await enviar(chave));
    const reenvio = await enviar(chave);
    descrever('Reenvio, mesma chave', reenvio);
    if (reenvio.status === 201 && reenvio.cabecalhos.get('Idempotency-Replayed') !== 'true') {
      anotar('Sem Redis não há onde lembrar a chave: o reenvio virou outro pedido.', 'ruim');
    }
    setOcupado(false);
  }

  async function cliqueDuplo() {
    setOcupado(true);
    const chave = crypto.randomUUID();
    const [a, b] = await Promise.all([enviar(chave), enviar(chave)]);
    descrever('Clique A', a);
    descrever('Clique B', b);
    setOcupado(false);
  }

  async function outroConteudo() {
    setOcupado(true);
    const chave = crypto.randomUUID();
    descrever('1º envio', await enviar(chave));
    descrever('Mesma chave, outro conteúdo', await enviar(chave, { ...PEDIDO_DEMO, cliente: 'Outro cliente' }));
    setOcupado(false);
  }

  return (
    <section className="cartao redis-bloco">
      <span className="redis-bloco__numero">3</span>
      <h2>Pedido que não duplica</h2>
      <p>
        A rede cai depois que o servidor criou o pedido, o app reenvia, e o cliente paga duas vezes. Para evitar isso, o
        app manda uma <code>Idempotency-Key</code>. A primeira requisição grava a chave com <code>SET NX</code> (só grava
        se não existir) marcada como <b>em andamento por 30 s</b>. Depois troca pelo id do pedido, guardado por 24 h.
      </p>
      <p>
        Reenvio com a mesma chave devolve o mesmo pedido. Dois envios ao mesmo tempo: um cria e o outro leva 409. Mesma
        chave com outro conteúdo é erro de quem chamou: 422.
      </p>
      <div className="redis-botoes">
        <button type="button" className="botao" onClick={reenviar} disabled={ocupado}>
          Enviar e reenviar
        </button>
        <button type="button" className="botao botao--secundario" onClick={cliqueDuplo} disabled={ocupado}>
          Clique duplo
        </button>
        <button type="button" className="botao botao--secundario" onClick={outroConteudo} disabled={ocupado}>
          Mesma chave, outro conteúdo
        </button>
      </div>
      <p className="redis-dica">Os pedidos criados aqui aparecem no quadro como "Demonstração do Redis".</p>
      <Registro linhas={linhas} />
      <p className="redis-se-cair">
        <b>Se o Redis cair:</b> o pedido é criado sem essa proteção, por decisão. Perder a venda é pior que um raro
        duplicado.
      </p>
    </section>
  );
}

function BlocoReserva({ token, pedidoId }: PropsBloco & { pedidoId: number | null }) {
  const { linhas, anotar } = useRegistro();
  const [estado, setEstado] = useState<ReservaEstado | null>(null);
  const [ocupado, setOcupado] = useState(false);

  const consultar = useCallback(async () => {
    if (pedidoId === null) return;
    const r = await requisitarDetalhado<ReservaEstado>(`/api/pedidos/${pedidoId}/reserva`, { token });
    if (r.status === 200 && r.dados) setEstado(r.dados);
  }, [pedidoId, token]);

  // Enquanto há reserva, pergunta ao Redis quanto falta (é o PTTL da chave, não um relógio da tela).
  useEffect(() => {
    if (!estado?.reservado) return;
    const intervalo = window.setInterval(() => void consultar(), 1000);
    return () => window.clearInterval(intervalo);
  }, [estado?.reservado, consultar]);

  async function reservar() {
    if (pedidoId === null) return;
    setOcupado(true);
    const r = await requisitarDetalhado(`/api/pedidos/${pedidoId}/reserva`, { metodo: 'POST', token });
    if (r.status === 200) anotar(`Pedido #${pedidoId} reservado por 2 min. A chave some sozinha quando o TTL zerar.`, 'bom');
    else anotar(`${r.status}: ${erroDe(r)}`, 'ruim');
    await consultar();
    setOcupado(false);
  }

  async function liberar() {
    if (pedidoId === null) return;
    setOcupado(true);
    const r = await requisitarDetalhado(`/api/pedidos/${pedidoId}/reserva`, { metodo: 'DELETE', token });
    if (r.status === 204) anotar('Reserva liberada: a chave foi apagada antes do prazo.', 'neutro');
    else anotar(`${r.status}: ${erroDe(r)}`, 'ruim');
    await consultar();
    setOcupado(false);
  }

  const reservado = estado?.reservado ?? false;

  return (
    <section className="cartao redis-bloco">
      <span className="redis-bloco__numero">4</span>
      <h2>Reserva com prazo</h2>
      <p>
        Como um assento bloqueado enquanto a pessoa paga: quem reserva segura o pedido por <b>2 minutos</b>. Se outra
        pessoa tentar mudar o status, leva 409 com o tempo que falta. Ninguém precisa limpar nada: a chave tem{' '}
        <b>TTL</b> e o Redis apaga sozinho.
      </p>
      <p>
        Reservar, conferir e liberar rodam em <b>Lua</b>, de uma vez. Se fossem dois comandos, duas pessoas poderiam ver
        o pedido livre no mesmo instante e as duas reservarem.
      </p>
      <div className="redis-botoes">
        <button type="button" className="botao" onClick={reservar} disabled={ocupado || pedidoId === null}>
          {reservado ? 'Renovar' : 'Reservar'} o pedido {pedidoId !== null ? `#${pedidoId}` : ''}
        </button>
        <button type="button" className="botao botao--secundario" onClick={liberar} disabled={ocupado || !reservado}>
          Liberar
        </button>
      </div>
      {reservado && estado && (
        <p className="redis-contador" aria-live="polite">
          <b>{estado.segundosRestantes} s</b> até o Redis apagar a reserva
          {estado.suaReserva ? ' (ela é sua)' : ' (de outra pessoa)'}
        </p>
      )}
      <Registro linhas={linhas} />
      <p className="redis-se-cair">
        <b>Se o Redis cair:</b> aqui ele não é ignorado. Reservar responde 503, porque dizer "reservado" sem estar seria
        pior que recusar.
      </p>
    </section>
  );
}
