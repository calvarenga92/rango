import { chaveDoEnvio, envioConcluido } from './idempotencia';

describe('chaveDoEnvio (Idempotency-Key do novo pedido)', () => {
  beforeEach(() => envioConcluido());

  it('reenvio do mesmo conteúdo leva a mesma chave', () => {
    const pedido = { cliente: 'Maria', itens: [1] };
    expect(chaveDoEnvio(pedido)).toBe(chaveDoEnvio({ ...pedido }));
  });

  it('conteúdo diferente leva chave nova', () => {
    expect(chaveDoEnvio({ cliente: 'Maria' })).not.toBe(chaveDoEnvio({ cliente: 'João' }));
  });

  it('depois que o pedido sai, o mesmo conteúdo vira pedido novo (chave nova)', () => {
    const primeira = chaveDoEnvio({ cliente: 'Maria' });
    envioConcluido();
    expect(chaveDoEnvio({ cliente: 'Maria' })).not.toBe(primeira);
  });
});
