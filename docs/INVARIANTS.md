# INVARIANTS.md — Regras que o código precisa preservar

Este documento lista as regras de implementação que **não aparecem nos nomes nem nas assinaturas**, mas
que quebram corretude, auditoria ou contrato se forem violadas numa refatoração. Cada regra diz **onde**
ela vive, **por que** existe e **o que quebra** se for removida.

As decisões de produto e seus custos (prazo em meses, moeda, tolerância do câmbio, cortes) estão em
[DECISIONS.md](DECISIONS.md); as premissas de negócio, em [SPEC.md](SPEC.md). Aqui fica só o "como" que
sustenta essas decisões.

Caminhos do backend são relativos a `backend/src/main/java/com/srm/credit_engine/`; os do frontend, a
`frontend/src/`.

---

## 1. Dinheiro e precificação

| Regra | Onde | Por quê / o que quebra |
|---|---|---|
| Arredondamento **HALF_EVEN só no final**, sobre valores calculados com precisão total | `domain/model/Settlement.create` | Arredondar o fator `1.025^12` em 6 casas daria 7435557.88; em 8 casas, 7435558.87. Só sem arredondamento intermediário se chega a 7435558.85. Os testes de empate em `CompoundDiscountPricingStrategyTest` falham se HALF_EVEN virar HALF_UP/HALF_DOWN |
| A strategy devolve o valor presente **já arredondado** em BRL; o engine usa esse mesmo valor para o deságio e para a conversão cambial | `domain/pricing/PricingStrategy`, `PricingEngine` | Premissa do golden case C3: USD = BRL arredondado ÷ taxa. Converter a partir do valor não arredondado muda o centavo |
| O engine **não conhece a fórmula**: só orquestra deságio e câmbio. A fórmula e a validação dos insumos pertencem à strategy do tipo | `PricingEngine`, `*Strategy` | Tipo novo = uma classe nova, sem tocar no engine. `PricingEngineTest` usa uma strategy de deságio fixo para provar isso |
| Duas strategies para o mesmo tipo **falham na inicialização** | `PricingEngine` (construtor) | Duas regras para o mesmo tipo tornariam o preço ambíguo; melhor não subir do que precificar errado |
| A taxa base vem de `app.pricing.default-base-rate`, nunca de constante no código | `PricingEngine`, `application.yml` | Garantido por `PricingEngineConfigurationTest` |
| Spreads são fração mensal (`0.025` = 2,5% a.m.) e são **gravados na liquidação** | `ChequePreDatadoStrategy`, `DuplicataMercantilStrategy`, `Settlement` | Auditoria: a liquidação precisa ser recalculável sem depender do código da época |
| A taxa de câmbio entra na precificação **na mesma escala em que é gravada** (`Settlement.RATE_SCALE` = 6) | `SettleReceivableUseCase`, `Settlement` | Se precificar com mais casas do que grava, o valor liquidado não é reproduzível a partir do registro |
| Prazo = meses de calendário, `ceil`, data da operação no fuso **America/Sao_Paulo** | `domain/pricing/TermCalculator` | Às 22h30 de Brasília ainda é "hoje", embora em UTC já seja amanhã. Usar a data UTC muda o prazo perto da meia-noite |
| Dinheiro trafega como **string decimal** no JSON (`"92859.94"`), com `toPlainString` | `infrastructure/config/JacksonConfig`, `OpenApiConfig` | Número JSON vira `double` no JavaScript e perde centavos acima de 2^53; `toPlainString` evita `"1E+2"`. O OpenAPI precisa documentar o mesmo formato |
| O frontend **nunca converte dinheiro para `number`** nem faz conta: só formata com `Intl.NumberFormat`, que aceita string | `api/types.ts`, `format.ts` | Todo cálculo financeiro é do backend; `"12345678901234567.89"` não pode perder centavos na tela |

---

## 2. Liquidação: idempotência, concorrência e imutabilidade

| Regra | Onde | Por quê / o que quebra |
|---|---|---|
| A liquidação **é** o registro de idempotência (`idempotency_key UNIQUE` + `request_hash`) | `Settlement`, `SettlementJpaEntity`, V1/V2 | A garantia é atômica com a própria liquidação. Ver [DECISIONS.md §1.5](DECISIONS.md) |
| O **formato do fingerprint** (`receivableId\|MOEDA` em SHA-256 hex) é persistido e não pode mudar | `application/service/SettlementRequestFingerprint` | Mudar o formato faz replays legítimos de liquidações antigas virarem `422`. `SettlementRequestFingerprintTest` fixa valores calculados fora do Java |
| O fingerprint cobre **só o que o cliente envia**: não inclui o instante nem a taxa | `SettlementRequestFingerprint` | Um retry chega em outro instante e pode encontrar outra taxa; ainda assim é o mesmo pedido |
| `422`, e não `409`, para mesma chave com pedido diferente; `409` para recebível já liquidado com outra chave | `api/error/GlobalExceptionHandler` | Segue o draft IETF do header `Idempotency-Key`. São erros distintos para o cliente |
| Chave de idempotência com **no máximo 128 caracteres**, normalizada (`trim`) | `application/service/IdempotencyKey` | Acompanha a coluna `VARCHAR(128)`; sem o limite, o valor estoura a coluna e vira `500` |
| O instante da liquidação vem do **relógio do servidor** (`Clock` injetado, UTC), nunca do cliente nem de valor padrão na entidade | `SettleCommand`, `ClockConfig`, `Settlement`, `SettlementJpaEntity` | O instante define o prazo e a taxa vigente. Relógio injetado também permite fixar o tempo nos testes |
| O status do recebível muda **em memória antes da precificação** | `SettleReceivableUseCase` | Recebível já liquidado retorna `409` mesmo quando o câmbio está indisponível |
| O `UPDATE ... WHERE version = ?` do recebível sai **antes do INSERT** da liquidação | `SettleReceivableUseCase`, `JpaReceivableRepository.update` | O UPDATE condicionado é o ponto de disputa: a requisição perdedora espera o commit da vencedora, afeta 0 linhas e recebe `OptimisticLockingFailureException` |
| Duas barreiras de versão no adaptador: comparação da versão do domínio com a da entidade **e** o flush com `WHERE version = ?` | `infrastructure/persistence/JpaReceivableRepository` | A primeira cobre o recebível lido em outra transação; a segunda, a corrida entre transações |
| Sem lock pessimista no repositório de recebíveis | `ReceivableJpaRepository` | A concorrência é por optimistic locking. Ver [DECISIONS.md §1.6](DECISIONS.md) |
| Quem perde a corrida tem a transação desfeita e o resultado é **decidido relendo o banco numa transação nova** (replay, `422` ou `409`) | `SettleReceivableUseCase` | Duplo clique ou retry simultâneo: as duas chamadas recebem a mesma liquidação |
| Se nenhuma liquidação concorrente explica a `DataIntegrityViolationException`, ela **é propagada** | `SettleReceivableUseCase` | Não mascarar bug (ex.: `CHECK` violado) como conflito de negócio |
| Com id `IDENTITY`, o INSERT sai no próprio `add`: a violação de `UNIQUE` chega ao chamador **dentro da transação** | `JpaSettlementRepository` | É o que permite tratar o conflito no caso de uso, e não no commit |
| Liquidação é **append-only**: sem setters na entidade, sem PUT/PATCH/DELETE na API, trigger no banco | `SettlementJpaEntity`, `SettlementController`, V2 | Vale até para quem acessa o banco fora da aplicação. Correção seria estorno (não implementado) |
| A regra de transição de status é do domínio (`Receivable.settle()`); a entidade JPA só copia o estado | `ReceivableJpaEntity` | Evita duplicar regra de negócio na persistência |

---

## 3. Câmbio

| Regra | Onde | Por quê / o que quebra |
|---|---|---|
| **Uma única regra** de "qual taxa vale agora", usada pela simulação e pela liquidação | `application/service/CurrentFxRateResolver` | A mais recente com vigência até o instante, dentro da janela de tolerância. O valor simulado precisa ser o valor liquidado |
| A liquidação **nunca chama o provedor externo**: lê a taxa gravada | `LocalFxRateProvider`, `SettleReceivableUseCase` | Sem chamada externa dentro da transação. Ver [DECISIONS.md §1.4](DECISIONS.md) |
| Timeout e retry **só na leitura** da cotação; a gravação acontece **uma vez**, depois do loop | `application/service/FxRateRefresher` | Repetir um INSERT após timeout poderia duplicar a taxa. `FxRateRefresherTest` prova que uma resposta tardia nunca é gravada |
| Nenhuma transação nem conexão de banco aberta durante a chamada remota | `FxRateRefresher` | Chamada lenta não pode segurar conexão do pool |
| Cada chamada ao provedor roda numa **thread virtual**; o timeout usa `future.cancel(true)` | `FxRateRefresher` | Interrompe a chamada que estourou sem prender threads de plataforma de um pool compartilhado |
| Resposta inválida do provedor **não é repetida** | `FxRateRefresher` | Não é falha transitória; repetir não adianta |
| Backoff linear (1x, 2x, ...) | `FxRateRefresher` | — |
| `rate` = quantas unidades de `quoteCurrency` valem 1 `baseCurrency` (USD/BRL = quantos BRL valem 1 USD) | `FxQuote`, `CreateFxRateRequest` | USD = BRL ÷ taxa. Inverter o sentido multiplica em vez de dividir |
| Códigos de moeda normalizados pelo **mesmo construtor do domínio** no cadastro e na consulta | `LocalFxRateProvider`, `CurrencyCode` | Evita `"usd"` e `"USD"` como pares distintos |
| Moeda de pagamento ausente = BRL | `CurrencyCode`, `SimulateCommand` | O título é emitido em reais |

---

## 4. Extrato

| Regra | Onde | Por quê / o que quebra |
|---|---|---|
| O `WHERE` **só recebe os filtros informados**; não usar `(:x IS NULL OR ...)` | `infrastructure/persistence/JdbcSettlementStatementReader` | O padrão com `IS NULL` leva o PostgreSQL a um plano genérico que ignora os índices da V3 |
| Todo valor entra por **bind**, nunca concatenado | `JdbcSettlementStatementReader` | SQL injection |
| O texto do cedente é **literal**: `%` e `_` são escapados no `ILIKE` | `JdbcSettlementStatementReader` | Sem escape, `"<tag>%"` casaria com qualquer cedente. Coberto por `SettlementStatementIntegrationTest` |
| Datas `from`/`to` são de calendário em **America/Sao_Paulo**, ambas inclusivas; viram o intervalo meio-aberto `[from, to+1dia)` | `GetSettlementStatementUseCase`, `StatementCriteria` | É como o operador enxerga a operação; o limite exclusivo inclui `23:59:59.999...` |
| Parâmetros de instante como `OffsetDateTime` | `JdbcSettlementStatementReader` | O driver mapeia para `timestamptz` sem depender do fuso da JVM |
| `count` e página são leituras distintas em READ COMMITTED | `GetSettlementStatementUseCase` | Aceitável: como liquidações são append-only, a única divergência possível é uma liquidação nova entre as duas leituras |
| Ordenação da mais recente para a mais antiga | `SettlementStatementReader` | — |

---

## 5. API, erros e observabilidade

| Regra | Onde | Por quê / o que quebra |
|---|---|---|
| Todo erro sai em **RFC 7807** (`application/problem+json`); nenhum erro de negócio vira `500` | `api/error/GlobalExceptionHandler` | O que chega ao `500` é bug, e o detalhe interno fica **só no log**. `GlobalExceptionHandlerTest` prova que a mensagem interna não vaza |
| Erros de Bean Validation devolvem **todos** os campos inválidos | `GlobalExceptionHandler` | O padrão do Spring responde só "Invalid request content" |
| `503` para taxa ausente ou velha e para provedor fora do ar; BRL segue disponível | `GlobalExceptionHandler`, `FxRateUnavailableException`, `FxProviderUnavailableException` | É uma condição operacional temporária, não um erro do cliente |
| A chave de idempotência vem no **header** `Idempotency-Key`, não no corpo | `SettleRequest`, `SettlementController` | Contrato do draft IETF |
| `201` para liquidação criada, `200` para replay | `SettlementOutcome.created` | O cliente distingue as duas situações |
| Simulação é `POST` e não persiste nada; usa o mesmo relógio e a mesma taxa da liquidação | `SimulationController`, `SimulateCommand` | Cálculo com corpo estruturado, não leitura de recurso. O valor simulado é o valor liquidado |
| Limites dos DTOs acompanham o schema (`assignor_name VARCHAR(160)`, `NUMERIC(19,2)`, `NUMERIC(19,6)`) | `RegisterReceivableRequest`, `CreateFxRateRequest` | Valor fora do limite seria `500` no banco em vez de `400` na entrada |
| `X-Request-Id` do cliente só é reaproveitado **se for seguro** (`[A-Za-z0-9._-]{1,64}`); senão, gera um novo | `api/filter/RequestIdFilter` | Valor livre no log permitiria injetar linhas falsas ou campos gigantes |
| `MDC.remove` no `finally` do filtro | `RequestIdFilter` | A thread volta ao pool e não pode levar o id para outra requisição |
| Tags de métrica só com **conjunto fechado** de valores; moeda desconhecida vira `other` | `application/service/SettlementObserver`, `CurrencyCode` (versão que não lança) | Entrada livre do cliente não pode criar séries novas (explosão de cardinalidade) |
| Um único timer `credit.settlement`: `count` por `outcome` = volume de negócio; percentis = latência | `SettlementObserver` | — |
| Métricas e logs **fora do fluxo de negócio** | `SettlementObserver` | O caso de uso não mistura regra com observabilidade |

---

## 6. Frontend

| Regra | Onde | Por quê / o que quebra |
|---|---|---|
| Mesmo formulário → **mesma Idempotency-Key**; o backend devolve a liquidação original em vez de criar outra | `api/idempotency.ts` | Sobrevive a duplo clique e a retry |
| O id do recebível cadastrado fica guardado **antes** de liquidar | `api/idempotency.ts`, `operator/settlementSession.ts` | O cadastro do recebível **não** é idempotente no backend: um retry após falha liquida o mesmo recebível em vez de cadastrar outro |
| Trocar só a moeda mantém o recebível e gera chave nova; trocar dados do recebível é uma operação nova | `api/idempotency.ts` | Mesma chave com outro pedido seria `422` |
| Falha de rede (`status` 0) reenvia com a **mesma** chave | `api/client.ts`, `shared/errorMessages.ts` | Para a liquidação, falha de rede é ambígua: ela pode ter sido gravada |
| Chamadas de liquidação enquanto uma está em andamento devolvem **a mesma Promise** | `operator/settlementSession.ts` | Botão desabilitado não basta: dois cliques no mesmo frame chegam antes de o React re-renderizar |
| "Só a última requisição vale": debounce, abort da anterior **e** checagem de que a resposta ainda é a corrente | `shared/latestRequestScheduler.ts` | O abort sozinho não basta: uma resposta já na fila de microtasks não é cancelada por ele |
| Valor antigo é exibido esmaecido enquanto o novo é calculado, e **some** quando há erro | `latestRequestScheduler.ts`, `index.css` (`.stale`) | Um valor antigo ao lado de um erro induziria o operador a erro |
| Debounce só para digitação; cliques (página, datas, moeda) buscam na hora | `statement/statementQuery.ts` | — |
| Trocar qualquer filtro do extrato volta para a página 1 | `statement/statementQuery.ts` | A página 7 de outro resultado pode nem existir; ficar nela mostraria uma lista vazia enganosa |
| O pedido do hook é comparado **por conteúdo** (JSON), não por referência | `shared/useLatestRequest.ts` | O objeto é recriado a cada render; comparar por referência dispararia uma requisição por render |
| Rebusca do extrato só quando `refreshKey` muda de fato | `statement/StatementGrid.tsx`, `App.tsx` | Idempotente sob o duplo efeito do `StrictMode` |
| Valor digitado é normalizado só trocando a vírgula decimal; sem separador de milhar, sem `number` | `operator/operatorForm.ts` | Mesmo limite do backend (`@Digits(integer = 17, fraction = 2)`). Regras de negócio continuam no backend |
| Mensagem ao operador decidida pelo `type` do problem, não pelo `detail` | `shared/errorMessages.ts` | O `type` é contrato estável; o `detail` é texto livre |
| Datas exibidas no fuso de São Paulo | `format.ts` | Mesmo fuso do filtro do extrato |
| Em desenvolvimento, o Vite faz proxy para o backend | `vite.config.ts` | O navegador vê uma origem só (5173): o backend não precisa de CORS |

---

## 7. Testes

| Regra | Onde | Por quê |
|---|---|---|
| Liquidação, concorrência, extrato e imutabilidade são testados contra **PostgreSQL real** (Testcontainers) | `support/PostgresIntegrationTest` e subclasses | Transação, constraint e trigger só existem no banco. Ver [DECISIONS.md §5](DECISIONS.md) |
| O banco de teste é **compartilhado e append-only**: nenhum teste limpa dados; cada um cria seus recebíveis, chaves e tags únicos | `PostgresIntegrationTest`, `SettlementStatementIntegrationTest` | O trigger da V2 impede `DELETE`. Filtrar pelo tag do próprio teste isola os resultados |
| Taxas de fixture são **históricas** (1 a 90 dias antes do relógio de teste); por isso a janela de tolerância nos testes é de 10 anos | `PostgresIntegrationTest`, `CreditEngineApiIntegrationTest` | Uma classe não pode mudar a taxa "vigente" de outra. O bloqueio por taxa velha é provado avançando o relógio |
| Asserções de métrica são sobre o **incremento**, não o valor absoluto | `SettlementObservabilityIntegrationTest` | O registry é compartilhado entre classes |
| O conflito de concorrência é **determinístico**: uma barreira no câmbio segura as threads até todas lerem a versão 0 | `support/GatedFxRateProvider`, `SettlementConcurrencyIntegrationTest` | Sem `sleep` e sem depender do escalonador. O teste também prova que quem barrou foi o `@Version`, não a `UNIQUE` |
| Relógio de teste fixo em **2026-12-07, meio-dia/tarde em São Paulo** | `support/IntegrationTestConfig`, `MutableClock`, `TermCalculatorTest` | Evita que o fuso interfira nos casos de calendário |
| Valores esperados calculados **fora do código** (jshell, `sha256sum`), nunca copiados da saída da implementação | `CompoundDiscountPricingStrategyTest`, `SettlementRequestFingerprintTest` | Teste que copia a saída do código não detecta erro |
| Casos de **empate em meio centavo** com base irreal de propósito | `CompoundDiscountPricingStrategyTest` | Nenhum golden case cai em empate; sem esses casos, trocar HALF_EVEN não quebraria teste nenhum |
| Sem Docker, os testes de integração são **pulados**, e a CI falha se algum for pulado | `PostgresIntegrationTest`, `.github/workflows/ci.yml` | Teste pulado não pode passar em silêncio |
