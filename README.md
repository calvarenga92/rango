# Rango — Rastreador de Pedidos

[![CI](https://github.com/calvarenga92/rango/actions/workflows/ci.yml/badge.svg)](https://github.com/calvarenga92/rango/actions/workflows/ci.yml)

Projeto pessoal de Claudio Alvarenga: um rastreador de pedidos de delivery, com API REST em Java + Spring Boot e duas interfaces web: a principal em React e uma segunda em Angular, feita para estudo. Cobre o ciclo de vida do pedido, do recebimento à entrega, com autenticação por JWT.

## No ar

- Interface em React (principal): https://rango-rastreador.vercel.app
- Interface em Angular (estudo): https://rango-angular.vercel.app
- API: https://foody-rastreador-api.onrender.com (saúde em `/api/saude`)

As duas interfaces usam a mesma API e o mesmo banco. Para entrar sem criar conta, use "Entrar como visitante" (`teste` / `123456`), ou crie uma conta no modo "cadastrar". A API roda no plano gratuito do Render e dorme quando fica ociosa, então a primeira requisição pode levar até um minuto. O banco é SQLite dentro do container e é recriado a cada novo deploy.

## Design e fluxo de UX

- [Telas no Figma](https://www.figma.com/design/1T4Btch5hCvofWmRGmQM6x?node-id=2-3253)
- [Fluxo de UX no Figma](https://www.figma.com/design/uTnOgVhzcVUIGBXPrWHoCf?node-id=26-402): do login ao pedido finalizado, com os estados de erro e a recusa de transição

## Organização

Optei por monorepo com `backend/` e `frontend/` no mesmo repositório. Para um projeto deste tamanho, um único clone e um único histórico de commits simplificam o trabalho, e a relação entre contrato de API e consumo fica visível lado a lado.

```
.
├── backend/           API REST — Java 21 + Spring Boot 3
├── frontend/          SPA — React + TypeScript + Vite
└── frontend-angular/  SPA — Angular 19 (mesma API, mesmo contrato de erro)
```

A interface em Angular é de estudo: repete o fluxo principal (login, quadro por status, avanço de status e novo pedido) com componentes standalone, signals, RxJS, interceptor de JWT e formulários reativos. Detalhes em [`frontend-angular/README.md`](frontend-angular/README.md).

## Como rodar

Pré-requisitos: JDK 21, Maven 3.9+ e Node 22+.

**Backend** (sobe em `http://localhost:8080`):

```bash
cd backend
mvn spring-boot:run
```

O banco SQLite é criado em `backend/rastreador.db` na primeira execução, pelas migrações Flyway de `db/migration/sqlite/`.

**Frontend** (sobe em `http://localhost:5173`):

```bash
cd frontend
npm install
npm run dev
```

**Frontend em Angular** (sobe em `http://localhost:4200`):

```bash
cd frontend-angular
npm install
npm start
```

**Com Oracle** (Oracle Database 23ai Free em Docker, perfil `oracle`):

```bash
cd backend
docker compose -f docker-compose.oracle.yml up -d
mvn spring-boot:run -Dspring-boot.run.profiles=oracle
```

O Oracle tem as próprias migrações, em `db/migration/oracle/`.

**Testes:**

```bash
cd backend
mvn verify
```

Os testes do Oracle (`PedidoOracleIT`) sobem um Oracle num container com Testcontainers; sem Docker na máquina eles são pulados. No GitHub Actions rodam sempre.

## API

Contrato OpenAPI gerado do código: [tela para testar as rotas](https://foody-rastreador-api.onrender.com/swagger-ui.html) e JSON em `/v3/api-docs`.

Todas as rotas abaixo de `/api/pedidos` exigem o header `Authorization: Bearer <token>`.

| Método | Rota | Descrição |
|---|---|---|
| POST | `/api/auth/cadastro` | Cria usuário e devolve o par de tokens (acesso e refresh) |
| POST | `/api/auth/login` | Autentica e devolve o par de tokens |
| POST | `/api/auth/renovar` | Troca o refresh token por um par novo (401 `SESSAO_EXPIRADA` se a sessão acabou) |
| POST | `/api/auth/sair` | Encerra a sessão: nenhum refresh token daquele login volta a valer |
| POST | `/api/pedidos` | Cria pedido com itens |
| GET | `/api/pedidos` | Lista pedidos, dos mais novos para os mais antigos: `status` (um ou mais), `pagina` (começa em 0) e `tamanho` (até 100). Total em `X-Total-Count`, próxima página em `Link` |
| GET | `/api/pedidos/{id}` | Busca pedido por id (cabeçalho `X-Cache`: `HIT`, `MISS` ou `BYPASS`; `ETag` com a versão) |
| PATCH | `/api/pedidos/{id}/status` | Atualiza o status do pedido (409 `PEDIDO_RESERVADO` se outra pessoa reservou; com `If-Match`, 412 `VERSAO_DESATUALIZADA` se o pedido mudou) |
| POST | `/api/pedidos/{id}/reserva` | Reserva o pedido por 2 min para quem chamou (renova se já for dele) |
| GET | `/api/pedidos/{id}/notificacoes` | Avisos do pedido, criados pelo consumidor da fila |
| GET | `/api/pedidos/{id}/reserva` | Estado da reserva lido do Redis: de quem é e quantos segundos faltam |
| DELETE | `/api/pedidos/{id}/reserva` | Libera a reserva (só o dono) |

`POST /api/pedidos` aceita o header opcional `Idempotency-Key`: reenviar com a mesma chave devolve o mesmo pedido (`Idempotency-Replayed: true`) em vez de criar outro.

Erros seguem um contrato único:

```json
{
  "codigo": "TRANSICAO_INVALIDA",
  "mensagem": "Não é possível mudar o status de RECEBIDO para ENTREGUE",
  "momento": "2026-10-16T20:53:52Z",
  "detalhes": ["opcional, usado em erro de validação"],
  "rastreio": "a1b2c3d4e5f6"
}
```

O front decide o que exibir pelo `codigo`, nunca pela mensagem. Assim o texto pode mudar no servidor sem quebrar a interface.

## Decisões técnicas

### O ciclo de vida do pedido mora no enum

As transições válidas estão declaradas em `StatusPedido`, não espalhadas pelo service:

```
RECEBIDO          → EM_PREPARO, CANCELADO
EM_PREPARO        → SAIU_PARA_ENTREGA, CANCELADO
SAIU_PARA_ENTREGA → ENTREGUE, CANCELADO
ENTREGUE          → (final)
CANCELADO         → (final)
```

Se a regra ficasse no service, qualquer rota nova de atualização precisaria lembrar de revalidar o fluxo. No enum, o estado é dono da própria regra e não existe caminho que a contorne. `Pedido.alterarStatus()` consulta essa regra e recusa o que não for permitido — a entidade tem comportamento, não só getters.

O enum também expõe `transicoesDisponiveis()`, que a API devolve em cada pedido. O front usa isso para renderizar só os botões realmente possíveis: a máquina de estados existe em um lugar só e os dois lados obedecem a ela.

### Dinheiro em BigDecimal

`double` não representa decimais exatamente — `0.1 + 0.2` dá `0.30000000000000004`. Num sistema de pedidos isso vira centavo errado. Valores monetários usam `BigDecimal` do banco até a serialização.

O valor total é calculado a partir dos itens, não armazenado em coluna. O preço unitário fica congelado no item no momento do pedido, então o total sempre bate — guardar o total criaria duas fontes de verdade capazes de divergir.

### Autenticação stateless com JWT

Cada requisição carrega o próprio token, e a API confere a assinatura sem ir ao banco. Isso permite escalar horizontalmente sem sticky session.

Senhas são gravadas com BCrypt, que tem salt próprio por senha e custo ajustável — feito para ser lento, ao contrário de MD5 e SHA.

**Login responde igual para e-mail inexistente e para senha errada.** É proposital: respostas diferentes permitem enumerar quem tem conta no sistema, o que vira insumo para phishing e força bruta direcionada.

### Sessão que se renova e pode ser encerrada

Um JWT não pode ser cancelado: quem copiar um usa até ele vencer. Por isso o token de acesso vale **15 minutos**, e quem mantém a pessoa logada é o refresh token, que vale até 7 dias e mora no banco.

- **Cada refresh token vale uma vez.** Renovar devolve outro par. Se um token já trocado reaparece, alguém o copiou; como não dá para saber quem é o dono, a sessão inteira cai. Há uma tolerância de 10 segundos para duas abas renovando juntas ou uma resposta que se perdeu na rede.
- **O banco guarda só o SHA-256.** Ler a tabela não dá acesso a nenhuma conta. Não é BCrypt porque o token tem 256 bits aleatórios: não há o que adivinhar.
- **Renovar não estica o prazo:** os 7 dias contam do login.
- **Nos fronts**, uma chamada recusada renova o token e se repete sozinha. Várias recusadas juntas esperam a mesma renovação. Falha de rede ou servidor ocupado não desloga ninguém.

Limites conhecidos: os tokens ficam no armazenamento do navegador, ao alcance de um XSS. Um cookie `HttpOnly` evitaria isso, mas aqui front e API estão em sites diferentes, e navegadores bloqueiam cookie de terceiros. No front em React a sessão é por aba: duplicar a aba copia o refresh token, e a segunda a renovar encerra as duas. Depois de sair, o token de acesso já emitido ainda vale até vencer.

### open-in-view desligado

O Spring Boot liga `spring.jpa.open-in-view` por padrão, mantendo a sessão do banco aberta até a resposta ser serializada. Isso esconde N+1 e segura conexão à toa. Com ele desligado, lazy loading fora da transação falha em desenvolvimento em vez de virar lentidão em produção.

Por isso o `PedidoRepository` traz pedido e itens com `join fetch` explícito.

### saveAndFlush na atualização de status

O `@PreUpdate` que atualiza `atualizadoEm` só dispara no flush, que por padrão acontece no commit — depois do método do service retornar. O resultado era uma resposta com o timestamp antigo, mesmo com o dado correto no banco. Encontrei isso testando a API, não em teste unitário: só aparece quando se olha a resposta HTTP de verdade.

A correção foi `saveAndFlush` apenas nesse ponto. Não é algo para espalhar: forçar flush em todo lugar anula o batching do Hibernate.

### Schema versionado (Flyway) e Hibernate só validando

O schema nasce de migrações revisadas à mão, e não do `ddl-auto`: toda mudança de banco vira um arquivo versionado, com histórico em `flyway_schema_history`. O Hibernate fica em `validate` e derruba a aplicação na subida se entidade e tabela divergirem. SQLite e Oracle têm pastas separadas, porque os tipos e os índices são diferentes.

O SQLite já existia antes do Flyway, criado pelo `ddl-auto`. Um banco desses tem as tabelas e nenhum histórico, e a V1 falharia nele. `MigracaoSqlite` descobre em que versão ele parou, registra esse ponto e aplica só o que falta, sem perder dado (`MigracaoSqliteTest` cobre cada ponto de partida). De quebra, entraram os índices que o `ddl-auto` nunca criou.

O perfil `oracle` roda a mesma API no Oracle 23ai.

Pontos que são do Oracle: `IDENTITY` (12c+) para gerar o id, `VARCHAR2(n CHAR)` para contar caracteres e não bytes, `NUMBER(10,2)` para dinheiro, `CHECK` com os status válidos (o banco também protege a regra) e índice explícito em `item_pedido.pedido_id` — o Oracle não indexa chave estrangeira sozinho, e sem ele o `join fetch` da listagem faria full scan.

O `jdbc.batch_size` agrupa INSERTs em lote. Com `IDENTITY` o Hibernate não consegue fazer batch de insert (precisa do id de volta a cada linha); se o volume de escrita crescer, a troca é para `SEQUENCE` com `allocationSize`.

### N+1 coberto por teste

`PedidoConsultasIT` (e o equivalente no Oracle) liga as estatísticas do Hibernate e conta as queries da listagem: são no máximo **3**, seja qual for o número de pedidos (ids da página, total e pedidos com itens). Se alguém trocar o `join fetch` por um `findAll()`, o teste quebra antes de chegar em produção.

### Paginação em duas consultas

Paginar direto a consulta com `join fetch` dos itens é uma armadilha: cada item é uma linha, o limite do banco cortaria pedidos no meio, então o Hibernate traz **tudo** e corta na memória. Aqui a primeira consulta pega só os ids da página e a segunda traz esses pedidos com os itens. A ordem é por data e depois por id: sem o desempate, dois pedidos do mesmo instante poderiam repetir ou sumir entre páginas.

O corpo continua sendo uma lista, e o total e a próxima página vão em cabeçalho. Sem parâmetros vêm os 100 mais novos. No quadro, os pedidos em andamento vêm todos, seguindo as páginas, porque um pedido antigo não pode sumir da cozinha; os finalizados vêm de 20 em 20, com "Ver mais".

### Duas pessoas no mesmo pedido

A coluna `versao` (`@Version`) faz o `UPDATE` conferir a versão lida. Sozinha, ela só protege duas gravações no mesmo instante. O caso comum é outro: a tela aberta há um minuto, e alguém já mudou o pedido. Por isso os fronts mandam no `If-Match` a versão que estavam mostrando; se ela ficou velha, a API responde 412 `VERSAO_DESATUALIZADA`, não grava nada, e a tela recarrega o quadro. Sem `If-Match`, vale só a regra de transição.

A reserva no Redis evita o conflito avisando antes; a versão garante no banco, mesmo com o Redis fora.

### Redis: cache, limite, idempotência e reserva com prazo

**Para ver funcionando:** a página **Redis ao vivo** (botão no topo do quadro, ou `/#redis` no React e `/redis` no Angular) tem um botão para cada uso, chamando a API de verdade, e mostra o que o Redis respondeu: `HIT`/`MISS`, o limite descendo, o reenvio devolvendo o mesmo pedido e a reserva com o TTL contando.

O Redis é acelerador e proteção, não fonte da verdade: o pedido mora no banco. Por isso a regra é **Redis fora não derruba a API**. Tudo passa por `RedisSeguro`: timeout de 300 ms e, depois de uma falha, 30 s sem tentar (um disjuntor simples, para não pagar o timeout em toda requisição). Sem `REDIS_URL` a API sobe igual, sem esses quatro recursos.

| uso | como | Redis fora |
|---|---|---|
| **Cache do pedido** (`GET /api/pedidos/{id}`) | cache-aside com TTL de 60 s; mudar o status apaga a chave **depois do commit** (apagar antes deixaria uma leitura concorrente regravar o status velho) | lê do banco |
| **Limite de requisições** | janela fixa de 1 min com `INCR` + `PEXPIRE` num script Lua (atômico); logado conta por usuário (120/min), anônimo por IP (30/min, protege o login de força bruta); estourou → 429 `LIMITE_REQUISICOES` com `Retry-After` | deixa passar |
| **Idempotência na criação** | `SET NX` marca "em andamento" por 30 s; criou → grava o id por 24 h; falhou → apaga. Mesma chave com outro corpo → 422 `CHAVE_IDEMPOTENCIA_REUTILIZADA`; ainda processando → 409 `REQUISICAO_EM_ANDAMENTO` | cria sem idempotência (pode duplicar num reenvio: perder a venda é pior) |
| **Reserva com prazo** | como assento bloqueado: `SET PX` com o dono, expira sozinha em 2 min; reservar, conferir e liberar (compare-and-delete) em Lua, para duas pessoas não verem "livre" ao mesmo tempo | reservar → 503 `SERVICO_INDISPONIVEL` (nunca "reservado" de mentira); mudar status segue |

O IP do anônimo é o **último** do `X-Forwarded-For`: o proxy do Render acrescenta o IP real no fim, e o começo do cabeçalho pode ser forjado pelo cliente. Os dois fronts mandam a `Idempotency-Key` no novo pedido: o mesmo conteúdo reenviado leva a mesma chave.

Testes: `RedisIT` e `RedisLimiteIT` sobem um Redis 7 de verdade (Testcontainers) e a esteira falha se forem pulados; `RedisForaIT` aponta para uma porta sem Redis e prova que a API segue funcionando; `RedisSeguroTest` cobre o disjuntor. Em produção, o Redis é um Key Value gratuito do Render na rede interna (`render.yaml`). Abrir a conexão tem prazo maior (3 s) que o de cada comando (300 ms): ela abre uma vez só, e no plano gratuito a primeira depois do boot passava de 300 ms.

### Fila: avisos do pedido com outbox e RabbitMQ

Criar o pedido ou mudar o status gera um aviso ao cliente (`GET /api/pedidos/{id}/notificacoes`), feito por um consumidor da fila e não dentro da requisição.

1. **Outbox:** o evento é gravado na tabela `evento_outbox`, na mesma transação do pedido. Entram os dois ou não entra nenhum.
2. **Publicador:** a cada 2 s lê os pendentes, em ordem, e só marca como publicado depois que o RabbitMQ confirma. Fila fora → o evento espera no banco e o pedido segue normal.
3. **Consumidor:** a entrega é pelo menos uma vez, então o mesmo evento pode chegar repetido; a chave única `evento_id` em `notificacao` garante um aviso só.
4. **Fila de falhas (DLQ):** três tentativas com espera crescente; falhou, a mensagem vai para `pedidos.notificacoes.falhas`, sem travar as outras.

Sem `AMQP_URL` a API sobe igual, sem gerar avisos. `/api/saude` mostra `fila`: `ligada`, `fora` ou `desligada`.

Testes: `FilaIT` sobe um RabbitMQ de verdade (Testcontainers) e derruba o servidor no meio; a esteira falha se for pulado. `FilaForaIT` e `OutboxTransacaoIT` rodam sem Docker.

### Métricas, alerta e teste de carga

**Métricas:** `/actuator/prometheus` traz o histograma de tempo por rota, JVM, conexões do banco e o que é do negócio (eventos pendentes na outbox, acertos do cache, Redis disponível). Só abre com o `METRICAS_TOKEN`; sem ele configurado, fica fechada.

**Alerta:** a cada minuto a API olha os últimos 5 e avisa com mais de 1% de erro 5xx, mais de 5% das chamadas acima de 500 ms (o mesmo que p95 acima da meta) ou evento parado na outbox. Avisa uma vez ao começar e uma ao normalizar, no log e, com `ALERTA_URL`, num webhook do Slack ou do Discord. Com menos de 20 chamadas não julga. Limite: a API fora do ar não avisa de si mesma; isso pede um monitor externo em `/api/saude`.

**Carga:** `node carga/carga.mjs` (sem dependências, só contra a própria máquina). 80% rastreiam, 10% listam, 5% criam e 5% mudam o status; 15 s por etapa, cliente e API no mesmo computador, com SQLite e sem Redis:

| usuários | req/s | p50 | p95 | p99 | erro 5xx |
|---|---|---|---|---|---|
| 1 | 214 | 4 ms | 10 ms | 17 ms | 0 |
| 10 | 432 | 7 ms | 107 ms | 172 ms | 0 |
| 25 | 830 | 22 ms | 87 ms | 172 ms | 0 |
| 50 | 665 | 65 ms | 156 ms | 239 ms | 0 |
| 100 | 610 | 157 ms | 279 ms | 366 ms | 0 |

De 25 usuários em diante a vazão para de crescer e só o tempo de resposta sobe: é o limite deste conjunto. São números de um computador local, não do servidor gratuito.

**O que a carga achou:** duas mudanças de status ao mesmo tempo davam 500 (`SQLITE_BUSY`). Agora quem perde a disputa refaz a transação, lê o pedido já atualizado e a regra decide; se nem assim der, a resposta é 503 com `Retry-After`. `PedidoConcorrenciaIT` falhava 10 de 10 antes da correção.

### Código de rastreio nos logs

Cada requisição ganha um código, e toda linha de log escrita por ela sai com ele: `[a1b2c3d4e5f6]`. O mesmo código volta no cabeçalho `X-Request-Id` e no campo `rastreio` do erro. Num erro 500, a tela mostra o código, e ele leva direto à linha com a causa.

- **Começo:** `RastreioFilter` roda antes da segurança, então 401 e 429 também têm código. No fim ele escreve uma linha com método, rota, status e tempo, sem a query e sem dado do usuário.
- **Código de fora:** quem chama pode mandar o seu em `X-Request-Id`. Só vale com letras, números, `-` e `_`, de 8 a 64 caracteres; o resto é trocado, para ninguém forjar uma linha de log.
- **Fila:** o aviso é criado segundos depois, em outra thread. O código vai dentro do evento da outbox, e o consumidor o recoloca no log.

### Esteira no GitHub Actions

Todo push e pull request na `main` roda `mvn verify` (unitários, integração, Oracle e Redis via Testcontainers) e `lint` + `build` do front. O deploy segue automático: API no Render por imagem Docker, front na Vercel.

### Front sem roteador e sem biblioteca de estado

A aplicação tem duas telas e a alternância depende só de estar autenticado ou não. React Router resolveria um problema que não existe aqui, e state manager também não: o estado é um contexto de autenticação e uma lista vinda da API.

Não adicionei biblioteca de estilo. O CSS é próprio, com variáveis e suporte a tema claro e escuro, para não trazer dependência que o projeto não precisa.

### Quatro estados em cada tela

Carregando, erro, vazio e sem permissão são tratados explicitamente, não só o caminho feliz. Lista vazia e sessão expirada são os dois que mais escapam e viram tela quebrada em produção.

### Atualização otimista com rollback

Mudar o status atualiza a interface antes da resposta chegar. Se a API recusar, o estado anterior é restaurado e o erro aparece. A percepção de velocidade melhora sem mentir sobre o resultado.

### Token em sessionStorage

Escolhi `sessionStorage` em vez de `localStorage`: a sessão morre quando a aba fecha, o que reduz a janela de exposição. Todas as leituras e escritas estão em `try/catch` — em navegação privada o acesso pode lançar, e nesse caso a sessão simplesmente vive em memória.

### Testes separados por tipo

Testes unitários (`*Test`) rodam no Surefire com `mvn test`: são rápidos e não sobem contexto. Testes de integração (`*IT`) rodam no Failsafe com `mvn verify`: sobem a aplicação inteira e batem na API real, passando pelo filtro JWT.

A separação permite rodar o ciclo rápido durante o desenvolvimento e o completo antes de cada push. São 106 testes no total, incluindo os que sobem Oracle, Redis e RabbitMQ de verdade, cobrindo a máquina de estados, o cálculo de valores, o fluxo de autenticação e os endpoints de pedido — incluindo os casos de recusa.

## O que eu faria com mais tempo

- **Flyway também no SQLite de produção.** No Oracle o schema já é versionado; o deploy gratuito ainda usa SQLite com `ddl-auto: update`.
- **Refresh token.** Hoje o token expira em 2 horas e o usuário precisa entrar de novo. O front já trata o 401 como sessão expirada, então o encaixe existe.
- **Paginação por cursor.** Por número de página, o banco ainda percorre as anteriores; com milhões de pedidos, continuar a partir do último visto é mais barato.
- **Testes de componente no front** com React Testing Library, cobrindo os quatro estados e o rollback da atualização otimista.
- **Docker Compose** para subir backend e frontend com um comando.
