// Idempotency-Key do "novo pedido": o mesmo conteúdo reenviado (rede caiu, clique duplo,
// tentar de novo depois de erro) leva a MESMA chave, e a API devolve o pedido já criado em
// vez de duplicar. Mudou o conteúdo ou o pedido saiu: a próxima chave é nova.
let ultimo: { corpo: string; chave: string } | null = null;

export function chaveDoEnvio(corpo: unknown): string {
  const json = JSON.stringify(corpo);
  if (!ultimo || ultimo.corpo !== json) {
    ultimo = { corpo: json, chave: crypto.randomUUID() };
  }
  return ultimo.chave;
}

export function envioConcluido(): void {
  ultimo = null;
}
