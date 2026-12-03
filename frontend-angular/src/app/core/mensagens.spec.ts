import { ErroApi } from './erro-api';
import { mensagemDoErro } from './mensagens';

describe('mensagemDoErro', () => {
  it('escolhe o texto pelo código, não pela mensagem do servidor', () => {
    const erro = new ErroApi(409, 'TRANSICAO_INVALIDA', 'Não é possível mudar o status de RECEBIDO para ENTREGUE');
    expect(mensagemDoErro(erro)).toBe('Esse pedido não pode ir para esse status.');
  });

  it('mostra os detalhes de validação quando vierem', () => {
    const erro = new ErroApi(400, 'DADOS_INVALIDOS', 'x', ['Cliente é obrigatório', 'Endereço de entrega é obrigatório']);
    expect(mensagemDoErro(erro)).toBe('Cliente é obrigatório Endereço de entrega é obrigatório');
  });

  it('código desconhecido cai na mensagem do servidor', () => {
    expect(mensagemDoErro(new ErroApi(418, 'NOVO_CODIGO', 'Texto do servidor'))).toBe('Texto do servidor');
  });

  it('erro que não é da API vira mensagem genérica', () => {
    expect(mensagemDoErro(new Error('boom'))).toBe('Ocorreu um erro inesperado.');
  });
});
