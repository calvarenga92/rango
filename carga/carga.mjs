// Teste de carga do Rango, em Node puro: node carga/carga.mjs [url] [segundos por etapa] [usuarios,por,etapa]
// 80% rastreiam um pedido, 10% listam, 5% criam e 5% mudam o status. Cada usuario espera a resposta
// antes da proxima chamada, entao a vazao e a que a API aguenta, nao a que o teste empurra.
const [url = 'http://localhost:8080', segundos = '15', etapas = '1,10,25,50,100'] = process.argv.slice(2)
if (!['localhost', '127.0.0.1'].includes(new URL(url).hostname)) {
  console.error('So contra a propria maquina: carga no servidor gratuito derruba a demonstracao.')
  process.exit(1)
}

let token
async function chamar(metodo, caminho, corpo) {
  const inicio = performance.now()
  let status = 0, dados = null
  try {
    const r = await fetch(url + caminho, {
      method: metodo,
      headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) },
      body: corpo && JSON.stringify(corpo),
      signal: AbortSignal.timeout(30_000),
    })
    const texto = await r.text()
    status = r.status
    try { dados = JSON.parse(texto) } catch { /* corpo vazio */ }
  } catch { /* status 0 = sem resposta */ }
  return { status, dados, ms: performance.now() - inicio }
}

const pedido = { cliente: 'Carga', enderecoEntrega: 'Rua Teste, 1', itens: [{ descricao: 'Pizza', quantidade: 1, precoUnitario: 54.9 }] }
const cadastro = await chamar('POST', '/api/auth/cadastro', { nome: 'Carga', email: `carga${Date.now()}@teste.com`, senha: 'senha12345' })
token = cadastro.dados?.token
if (!token) { console.error('cadastro falhou:', cadastro.status); process.exit(1) }

const ids = []
for (let i = 0; i < 50; i++) ids.push((await chamar('POST', '/api/pedidos', pedido)).dados.id)
const umId = () => ids[Math.floor(Math.random() * ids.length)]

async function acao() {
  const n = Math.random()
  if (n < 0.8) return ['rastrear', await chamar('GET', `/api/pedidos/${umId()}`)]
  if (n < 0.9) return ['listar', await chamar('GET', '/api/pedidos')]
  if (n < 0.95) return ['criar', await chamar('POST', '/api/pedidos', pedido)]
  return ['status', await chamar('PATCH', `/api/pedidos/${umId()}/status`, { status: 'EM_PREPARO' })]
}

const p = (v, q) => v.length ? Math.round(v[Math.min(v.length - 1, Math.floor(v.length * q))]) : '-'
const linha = (nome, usuarios, rs, s) => {
  const ms = rs.map(r => r.ms).sort((a, b) => a - b)
  const falhas = rs.filter(r => r.status === 0 || r.status >= 500).length
  return { acao: nome, usuarios, total: rs.length, 'req/s': Math.round(rs.length / s), p50: p(ms, .5), p95: p(ms, .95), p99: p(ms, .99),
    'falhas %': +(falhas / rs.length * 100).toFixed(2) }
}

for (const usuarios of etapas.split(',').map(Number)) {
  const rs = [], inicio = performance.now(), fim = inicio + segundos * 1000
  await Promise.all(Array.from({ length: usuarios }, async () => {
    while (performance.now() < fim) { const [nome, r] = await acao(); rs.push({ nome, ...r }) }
  }))
  const s = (performance.now() - inicio) / 1000
  console.table([linha('TUDO', usuarios, rs, s), ...['rastrear', 'listar', 'criar', 'status'].map(n => linha(n, usuarios, rs.filter(r => r.nome === n), s)).filter(l => l.total)])
  const porStatus = {}; for (const r of rs) porStatus[r.status] = (porStatus[r.status] ?? 0) + 1
  console.log('status:', porStatus)
}
console.log('saude:', (await chamar('GET', '/api/saude')).dados)
