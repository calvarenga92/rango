import { StatusPedido } from '../core/tipos';

export const ROTULO_STATUS: Record<StatusPedido, string> = {
  RECEBIDO: 'Recebido',
  EM_PREPARO: 'Em preparo',
  SAIU_PARA_ENTREGA: 'Saiu para entrega',
  ENTREGUE: 'Entregue',
  CANCELADO: 'Cancelado',
};

export const ACAO_STATUS: Record<StatusPedido, string> = {
  RECEBIDO: 'Voltar para recebido',
  EM_PREPARO: 'Iniciar preparo',
  SAIU_PARA_ENTREGA: 'Saiu para entrega',
  ENTREGUE: 'Marcar como entregue',
  CANCELADO: 'Cancelar',
};

export interface Coluna {
  id: string;
  titulo: string;
  status: StatusPedido[];
}

/** Entregue e Cancelado são finais e dividem a mesma coluna. */
export const COLUNAS: Coluna[] = [
  { id: 'recebido', titulo: 'Recebido', status: ['RECEBIDO'] },
  { id: 'em_preparo', titulo: 'Em preparo', status: ['EM_PREPARO'] },
  { id: 'saiu_para_entrega', titulo: 'Saiu para entrega', status: ['SAIU_PARA_ENTREGA'] },
  { id: 'finalizados', titulo: 'Finalizados', status: ['ENTREGUE', 'CANCELADO'] },
];
