import { sessao } from './sessao';
import type { CorpoErro, TokenResponse } from './tipos';

const BASE_URL = import.meta.env.VITE_API_URL ?? 'http://localhost:8080';

export class ErroApi extends Error {
  readonly codigo: string;
  readonly status: number;
  readonly detalhes: string[];
  readonly rastreio?: string;

  constructor(status: number, corpo: Partial<CorpoErro>) {
    super(corpo.mensagem ?? 'Não foi possível completar a operação');
    this.name = 'ErroApi';
    this.status = status;
    this.codigo = corpo.codigo ?? 'ERRO_DESCONHECIDO';
    this.detalhes = corpo.detalhes ?? [];
    this.rastreio = corpo.rastreio;
  }
}

interface Opcoes {
  metodo?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';
  corpo?: unknown;
  cabecalhos?: Record<string, string>;
}

// A API roda no plano gratuito do Render, que desliga depois de ~15 min sem
// uso e leva até 1 min para ligar. Se a última resposta foi há mais de 10 min
// e a chamada demora, a interface avisa que o servidor está ligando.
const PARADA_MS = 10 * 60_000;
const DEMORA_MS = 2_500;
let ultimaResposta = 0;
let ligando = false;
const ouvintes = new Set<(ligando: boolean) => void>();

function marcarLigando(valor: boolean) {
  if (ligando === valor) return;
  ligando = valor;
  ouvintes.forEach((ouvinte) => ouvinte(valor));
}

export const servidor = {
  /** Avisa `true` enquanto a API está ligando e `false` quando ela responde. */
  ouvir(ouvinte: (ligando: boolean) => void) {
    ouvintes.add(ouvinte);
    ouvinte(ligando);
    return () => {
      ouvintes.delete(ouvinte);
    };
  },
  /** Acorda a API antes de alguém precisar dela. */
  acordar() {
    requisitar('/api/saude').catch(() => {});
  },
};

export async function requisitar<T>(caminho: string, opcoes: Opcoes = {}): Promise<T> {
  const inicio = Date.now();
  const temporizador =
    inicio - ultimaResposta > PARADA_MS
      ? window.setTimeout(() => {
          // Só avisa se o servidor não respondeu nada desde que esta chamada saiu.
          if (ultimaResposta < inicio) marcarLigando(true);
        }, DEMORA_MS)
      : undefined;
  try {
    return await chamar<T>(caminho, opcoes);
  } finally {
    window.clearTimeout(temporizador);
  }
}

function buscar(caminho: string, { metodo = 'GET', corpo, cabecalhos }: Opcoes, token: string | null) {
  return fetch(`${BASE_URL}${caminho}`, {
    method: metodo,
    headers: {
      ...(corpo !== undefined ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...cabecalhos,
    },
    body: corpo !== undefined ? JSON.stringify(corpo) : undefined,
  });
}

/**
 * Põe o token nas rotas que pedem login. Token recusado: renova e repete a chamada uma vez, sem a tela notar.
 * Se a sessão acabou de verdade, devolve o 401; se a renovação falhou por outro motivo, devolve esse motivo,
 * porque servidor ocupado não é sessão expirada.
 */
async function enviar(caminho: string, opcoes: Opcoes): Promise<Response> {
  const token = caminho.startsWith('/api/pedidos') ? sessao.token() : null;
  const resposta = await buscar(caminho, opcoes, token);
  if (resposta.status !== 401 || token === null) return resposta;

  const falha = await renovar(token);
  if (falha) return falha.status === 401 ? resposta : falha.clone();
  return buscar(caminho, opcoes, sessao.token());
}

let renovacao: Promise<Response | null> | null = null;

/** Nulo = há token novo. Chamadas recusadas juntas esperam a mesma renovação: cada refresh token vale uma vez. */
async function renovar(recusado: string): Promise<Response | null> {
  if (sessao.token() !== recusado) return null;
  renovacao ??= trocarPar().finally(() => {
    renovacao = null;
  });
  return renovacao;
}

async function trocarPar(): Promise<Response | null> {
  const refreshToken = sessao.refresh();
  const resposta = await buscar('/api/auth/renovar', { metodo: 'POST', corpo: { refreshToken: refreshToken ?? '-' } }, null);
  if (!resposta.ok) return resposta;
  const par = (await resposta.json()) as TokenResponse;
  // quem clicou em Sair no meio da renovação continua fora
  if (sessao.refresh() === refreshToken) sessao.guardar(par);
  return null;
}

async function chamar<T>(caminho: string, opcoes: Opcoes): Promise<T> {
  let resposta: Response;

  try {
    resposta = await enviar(caminho, opcoes);
  } catch {
    marcarLigando(false);
    throw new ErroApi(0, {
      codigo: 'SEM_CONEXAO',
      mensagem: 'Não foi possível falar com o servidor.',
    });
  }

  // Qualquer resposta, até de erro, quer dizer que o servidor está de pé.
  ultimaResposta = Date.now();
  marcarLigando(false);

  const texto = await resposta.text();
  const dados = texto ? (JSON.parse(texto) as unknown) : null;

  if (!resposta.ok) {
    throw new ErroApi(resposta.status, (dados ?? {}) as Partial<CorpoErro>);
  }

  return dados as T;
}

export interface RespostaDetalhada<T> {
  status: number;
  dados: T | null;
  cabecalhos: Headers;
  ms: number;
}

/**
 * Como requisitar, mas sem lançar erro em 4xx/5xx e devolvendo status, cabeçalhos e tempo.
 * Usado na página "Redis ao vivo", que mostra justamente o que a API respondeu e por quê.
 */
export async function requisitarDetalhado<T>(caminho: string, opcoes: Opcoes = {}): Promise<RespostaDetalhada<T>> {
  const inicio = performance.now();
  try {
    const resposta = await enviar(caminho, opcoes);
    ultimaResposta = Date.now();
    marcarLigando(false);
    const texto = await resposta.text();
    return {
      status: resposta.status,
      dados: texto ? (JSON.parse(texto) as T) : null,
      cabecalhos: resposta.headers,
      ms: Math.round(performance.now() - inicio),
    };
  } catch {
    return { status: 0, dados: null, cabecalhos: new Headers(), ms: Math.round(performance.now() - inicio) };
  }
}
