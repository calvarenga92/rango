import { useCallback, useEffect, useState } from 'react';
import { ErroApi, requisitar } from '../api/client';
import { chaveDoEnvio, envioConcluido } from '../api/idempotencia';
import type { NovoPedido, Pedido, StatusPedido } from '../api/tipos';
import { useAuth } from '../auth/contexto';
import { buscarEmAndamento, buscarFinalizados, juntar } from './buscarPedidos';
import { STATUS_FINAIS } from './rotulos';

type Situacao = 'carregando' | 'pronto' | 'erro';

export function usePedidos() {
  const { token, sair } = useAuth();

  const [pedidos, setPedidos] = useState<Pedido[]>([]);
  const [situacao, setSituacao] = useState<Situacao>('carregando');
  const [erro, setErro] = useState<unknown>(null);
  const [finalizados, setFinalizados] = useState({ total: 0, paginas: 1, temMais: false });

  const buscarTudo = useCallback(async () => {
    const [emAndamento, ultimos] = await Promise.all([buscarEmAndamento(token), buscarFinalizados(token, 0)]);
    setPedidos(juntar(emAndamento, ultimos.pedidos));
    setFinalizados({ total: ultimos.total, paginas: 1, temMais: ultimos.temProxima });
  }, [token]);

  const carregar = useCallback(async () => {
    setSituacao('carregando');
    setErro(null);

    try {
      await buscarTudo();
      setSituacao('pronto');
    } catch (causa) {
      setErro(causa);
      setSituacao('erro');
    }
  }, [buscarTudo]);

  const verMaisFinalizados = useCallback(async () => {
    const proxima = await buscarFinalizados(token, finalizados.paginas);
    setPedidos((atuais) => juntar(atuais, proxima.pedidos));
    setFinalizados((f) => ({ total: proxima.total, paginas: f.paginas + 1, temMais: proxima.temProxima }));
  }, [token, finalizados.paginas]);

  useEffect(() => {
    void carregar();
  }, [carregar]);

  const criar = useCallback(
    async (novo: NovoPedido) => {
      const criado = await requisitar<Pedido>('/api/pedidos', {
        metodo: 'POST',
        corpo: novo,
        token,
        cabecalhos: { 'Idempotency-Key': chaveDoEnvio(novo) },
      });
      envioConcluido();
      setPedidos((atuais) => [criado, ...atuais]);
    },
    [token],
  );

  // Atualizacao otimista: a tela muda antes da resposta e volta atras se a API recusar.
  const alterarStatus = useCallback(
    async (id: number, status: StatusPedido) => {
      const anteriores = pedidos;
      const versao = pedidos.find((p) => p.id === id)?.versao;

      setPedidos((atuais) =>
        atuais.map((pedido) =>
          pedido.id === id
            ? { ...pedido, status, transicoesDisponiveis: [], atualizadoEm: new Date().toISOString() }
            : pedido,
        ),
      );

      try {
        const atualizado = await requisitar<Pedido>(`/api/pedidos/${id}/status`, {
          metodo: 'PATCH',
          corpo: { status },
          token,
          cabecalhos: versao === undefined ? undefined : { 'If-Match': `"${versao}"` },
        });
        setPedidos((atuais) => atuais.map((p) => (p.id === id ? atualizado : p)));
        if (STATUS_FINAIS.includes(status)) setFinalizados((f) => ({ ...f, total: f.total + 1 }));
      } catch (causa) {
        setPedidos(anteriores);
        // Outra pessoa mudou o pedido antes: mostra como ele está agora, sem apagar o quadro da tela.
        if (causa instanceof ErroApi && (causa.status === 409 || causa.status === 412)) await buscarTudo().catch(() => {});
        throw causa;
      }
    },
    [pedidos, token, buscarTudo],
  );

  return { pedidos, finalizados, verMaisFinalizados, situacao, erro, carregar, criar, alterarStatus, sair };
}
