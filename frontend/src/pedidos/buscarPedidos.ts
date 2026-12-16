import { ErroApi, requisitarDetalhado } from '../api/client';
import type { CorpoErro, Pedido, StatusPedido } from '../api/tipos';
import { STATUS_FINAIS } from './rotulos';

const EM_ANDAMENTO: StatusPedido[] = ['RECEBIDO', 'EM_PREPARO', 'SAIU_PARA_ENTREGA'];
export const FINALIZADOS_POR_VEZ = 20;

interface Pagina {
  pedidos: Pedido[];
  total: number;
  temProxima: boolean;
}

async function buscarPagina(token: string | null, status: StatusPedido[], pagina: number, tamanho: number): Promise<Pagina> {
  const filtro = new URLSearchParams(status.map((s) => ['status', s]));
  const r = await requisitarDetalhado<Pedido[]>(`/api/pedidos?${filtro}&pagina=${pagina}&tamanho=${tamanho}`, { token });
  if (r.status === 0) throw new ErroApi(0, { codigo: 'SEM_CONEXAO' });
  if (r.status !== 200 || !r.dados) throw new ErroApi(r.status, (r.dados ?? {}) as Partial<CorpoErro>);
  return {
    pedidos: r.dados,
    total: Number(r.cabecalhos.get('X-Total-Count') ?? r.dados.length),
    temProxima: r.cabecalhos.get('Link')?.includes('rel="next"') ?? false,
  };
}

/** Todos os pedidos em andamento: nenhum pode sumir do quadro por ser antigo. */
export async function buscarEmAndamento(token: string | null): Promise<Pedido[]> {
  const pedidos: Pedido[] = [];
  for (let pagina = 0; ; pagina += 1) {
    const atual = await buscarPagina(token, EM_ANDAMENTO, pagina, 100);
    pedidos.push(...atual.pedidos);
    if (!atual.temProxima) return pedidos;
  }
}

/** Finalizados só crescem: vêm em páginas, dos mais novos para os mais antigos. */
export function buscarFinalizados(token: string | null, pagina: number): Promise<Pagina> {
  return buscarPagina(token, STATUS_FINAIS, pagina, FINALIZADOS_POR_VEZ);
}

/** Junta sem repetir: um pedido pode mudar de página ou de status entre duas chamadas. Vale o mais recente. */
export function juntar(...listas: Pedido[][]): Pedido[] {
  const porId = new Map<number, Pedido>();
  for (const pedido of listas.flat()) {
    const outro = porId.get(pedido.id);
    if (!outro || pedido.versao >= outro.versao) porId.set(pedido.id, pedido);
  }
  return [...porId.values()];
}
