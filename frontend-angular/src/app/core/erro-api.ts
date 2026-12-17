import { HttpErrorResponse } from '@angular/common/http';
import { CorpoErro } from './tipos';

/** Falha da API já traduzida para o contrato de erro (codigo + detalhes). */
export class ErroApi extends Error {
  constructor(
    readonly status: number,
    readonly codigo: string,
    mensagem: string,
    readonly detalhes: string[] = [],
    readonly rastreio?: string,
  ) {
    super(mensagem);
    this.name = 'ErroApi';
  }

  static de(resposta: HttpErrorResponse): ErroApi {
    // status 0 = a requisição nem chegou ao servidor (rede, CORS, API dormindo)
    if (resposta.status === 0) {
      return new ErroApi(0, 'SEM_CONEXAO', 'Não foi possível falar com o servidor.');
    }
    const corpo = (typeof resposta.error === 'object' && resposta.error ? resposta.error : {}) as Partial<CorpoErro>;
    return new ErroApi(
      resposta.status,
      corpo.codigo ?? 'ERRO_DESCONHECIDO',
      corpo.mensagem ?? 'Não foi possível completar a operação',
      corpo.detalhes ?? [],
      corpo.rastreio,
    );
  }
}
