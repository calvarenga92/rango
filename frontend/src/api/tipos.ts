export type StatusPedido =
  | 'RECEBIDO'
  | 'EM_PREPARO'
  | 'SAIU_PARA_ENTREGA'
  | 'ENTREGUE'
  | 'CANCELADO';

export interface ItemPedido {
  id: number;
  descricao: string;
  quantidade: number;
  precoUnitario: number;
  subtotal: number;
}

export interface Pedido {
  id: number;
  cliente: string;
  enderecoEntrega: string;
  status: StatusPedido;
  transicoesDisponiveis: StatusPedido[];
  itens: ItemPedido[];
  valorTotal: number;
  criadoEm: string;
  atualizadoEm: string;
  /** Volta no If-Match ao mudar o status: se o pedido mudou desde a leitura, a API recusa (412). */
  versao: number;
}

export interface NovoItem {
  descricao: string;
  quantidade: number;
  precoUnitario: number;
}

export interface NovoPedido {
  cliente: string;
  enderecoEntrega: string;
  itens: NovoItem[];
}

export interface Credenciais {
  email: string;
  senha: string;
}

export interface TokenResponse {
  token: string;
  tipo: string;
  expiraEmSegundos: number;
  /** Vale uma vez: trocá-lo em /api/auth/renovar devolve outro par. */
  refreshToken: string;
  refreshExpiraEmSegundos: number;
}

export interface CorpoErro {
  codigo: string;
  mensagem: string;
  momento: string;
  detalhes?: string[];
  /** Código da requisição no log da API. */
  rastreio?: string;
}
