import { useCallback, useMemo, useState, type ReactNode } from 'react';
import { requisitar } from '../api/client';
import { sessao } from '../api/sessao';
import type { Credenciais, TokenResponse } from '../api/tipos';
import { AuthContext, type Autenticacao } from './contexto';

export function AuthProvider({ children }: { children: ReactNode }) {
  const [autenticado, setAutenticado] = useState(() => sessao.token() !== null);

  const abrir = useCallback(async (rota: 'login' | 'cadastro', corpo: unknown) => {
    sessao.guardar(await requisitar<TokenResponse>(`/api/auth/${rota}`, { metodo: 'POST', corpo }));
    setAutenticado(true);
  }, []);

  const entrar = useCallback((credenciais: Credenciais) => abrir('login', credenciais), [abrir]);

  const cadastrar = useCallback(
    (nome: string, credenciais: Credenciais) => abrir('cadastro', { nome, ...credenciais }),
    [abrir],
  );

  const sair = useCallback(() => {
    const refreshToken = sessao.refresh();
    sessao.limpar();
    setAutenticado(false);
    // A tela sai na hora; sem rede, o refresh token esquecido aqui vence sozinho.
    if (refreshToken) requisitar('/api/auth/sair', { metodo: 'POST', corpo: { refreshToken } }).catch(() => {});
  }, []);

  const valor = useMemo<Autenticacao>(
    () => ({ autenticado, entrar, cadastrar, sair }),
    [autenticado, entrar, cadastrar, sair],
  );

  return <AuthContext value={valor}>{children}</AuthContext>;
}
