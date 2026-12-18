import { ErroApi } from './erro-api';

const POR_CODIGO: Record<string, string> = {
  SEM_CONEXAO: 'Não foi possível falar com o servidor. Confira se a API está no ar.',
  CREDENCIAIS_INVALIDAS: 'E-mail ou senha incorretos.',
  EMAIL_JA_CADASTRADO: 'Já existe uma conta com esse e-mail.',
  DADOS_INVALIDOS: 'Confira os campos informados.',
  TRANSICAO_INVALIDA: 'Esse pedido não pode ir para esse status.',
  VERSAO_DESATUALIZADA: 'Esse pedido mudou enquanto você olhava. O quadro foi atualizado: confira e tente de novo.',
  SERVICO_OCUPADO: 'Muita gente mexendo ao mesmo tempo. Tente de novo em instantes.',
  PEDIDO_NAO_ENCONTRADO: 'Pedido não encontrado.',
  NAO_AUTENTICADO: 'Sua sessão expirou. Entre novamente.',
  SESSAO_EXPIRADA: 'Sua sessão expirou. Entre novamente.',
  LIMITE_REQUISICOES: 'Muitas ações em pouco tempo. Aguarde alguns segundos e tente de novo.',
  REQUISICAO_EM_ANDAMENTO: 'Esse pedido ainda está sendo criado. Aguarde um instante.',
  CHAVE_IDEMPOTENCIA_REUTILIZADA: 'Não foi possível confirmar esse pedido. Tente enviar de novo.',
  PEDIDO_RESERVADO: 'Outra pessoa está mexendo nesse pedido agora. Tente de novo em instantes.',
  SERVICO_INDISPONIVEL: 'Esse recurso está indisponível no momento. Tente de novo em instantes.',
};

/** Texto para o usuário, escolhido pelo código do erro (a mensagem do servidor é só o último recurso). */
export function mensagemDoErro(erro: unknown): string {
  if (erro instanceof ErroApi) {
    if (erro.detalhes.length > 0) return erro.detalhes.join(' ');
    // falha nossa: o código leva direto às linhas de log desta chamada
    if (erro.codigo === 'ERRO_INTERNO' && erro.rastreio) {
      return `Algo deu errado do nosso lado. Se continuar, informe o código ${erro.rastreio}.`;
    }
    return POR_CODIGO[erro.codigo] ?? erro.message;
  }
  return 'Ocorreu um erro inesperado.';
}
