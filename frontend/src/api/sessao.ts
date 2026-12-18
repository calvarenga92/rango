import type { TokenResponse } from './tipos';

const CHAVE_TOKEN = 'rastreador.token';
const CHAVE_REFRESH = 'rastreador.refresh';

function ler(chave: string): string | null {
  try {
    return sessionStorage.getItem(chave);
  } catch {
    return null;
  }
}

let token = ler(CHAVE_TOKEN);
let refresh = ler(CHAVE_REFRESH);

/** O par de tokens do login. Vive na memória; o sessionStorage só serve para sobreviver ao recarregar. */
export const sessao = {
  token: () => token,
  refresh: () => refresh,
  guardar(par: TokenResponse) {
    token = par.token;
    refresh = par.refreshToken;
    try {
      sessionStorage.setItem(CHAVE_TOKEN, token);
      sessionStorage.setItem(CHAVE_REFRESH, refresh);
    } catch {
      // navegacao privada ou storage bloqueado: a sessao vive so em memoria
    }
  },
  limpar() {
    token = null;
    refresh = null;
    try {
      sessionStorage.removeItem(CHAVE_TOKEN);
      sessionStorage.removeItem(CHAVE_REFRESH);
    } catch {
      // nada a fazer
    }
  },
};
