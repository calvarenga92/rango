# Rango — front em Angular

Segunda interface do Rango, em **Angular 19**, feita para estudo e consumindo a mesma API Java + Spring Boot do front em React (`../frontend`), que segue como a principal. Mostra o mesmo contrato de API atendido por outro framework.

No ar: https://rango-angular.vercel.app (deploy pela CLI da Vercel: `npx vercel deploy --prod` dentro desta pasta).

## O que tem

- **Componentes standalone** e o novo controle de fluxo (`@if`, `@for`), rotas com `loadComponent` (cada tela é um chunk separado).
- **Signals** para o estado da tela (`signal`, `computed`, `toSignal`); **RxJS** onde há fluxo no tempo: o quadro se atualiza a cada 15 s com `timer` + `exhaustMap` (não empilha chamada enquanto a API do Render acorda) e `takeUntilDestroyed`.
- **HttpClient com interceptor funcional** (`core/auth.interceptor.ts`): põe o Bearer token só nas chamadas à API, converte toda falha no contrato de erro (`ErroApi` com `codigo` e `detalhes`) e, num 401, encerra a sessão e volta ao login.
- **Guards funcionais**: quem não tem token não entra no quadro; quem tem não vê o login.
- **Formulários reativos** tipados com `FormArray` para os itens do pedido e prévia do total (o valor que vale é o que o backend devolve).
- **O texto de erro sai do `codigo`, nunca da mensagem do servidor** (`core/mensagens.ts`), igual ao front em React.
- As regras de transição de status são do backend: o card só mostra os botões de `transicoesDisponiveis`; um `TRANSICAO_INVALIDA` (409) ou `VERSAO_DESATUALIZADA` (412, outra pessoa mudou antes) vira aviso e o quadro recarrega.
- **Paginação**: `expand` segue o `Link` até trazer todos os pedidos em andamento; os finalizados vêm de 20 em 20.

## Como rodar

```bash
cd backend && mvn spring-boot:run            # API em http://localhost:8080
cd frontend-angular && npm install && npm start   # http://localhost:4200
```

Conta de visitante: `teste` / `123456` (criada pela API ao ligar). O `ng serve` usa a API local (`environment.development.ts`); o `ng build` aponta para a API do Render (`environment.ts`).

## Testes

```bash
npm test -- --watch=false --browsers=ChromeHeadless
```

21 testes (Jasmine + Karma): interceptor com `HttpTestingController` (token, erro por código, sem conexão, 401), mensagens por código, guard e o quadro (colunas por status, botões vindos do backend, `TRANSICAO_INVALIDA`, "Ver mais") e o serviço (páginas, `If-Match`).
