# SRM Credit Engine

Motor de precificação e liquidação de recebíveis (duplicatas e cheques pré-datados) com pagamento em
BRL ou USD. O operador simula o deságio em tempo real, liquida de forma idempotente e auditável e
consulta o extrato filtrado.

| Documento | Conteúdo |
|---|---|
| [docs/SPEC.md](docs/SPEC.md) | Premissas para as ambiguidades, perguntas ao negócio, critérios de aceite |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Decisões, cortes e o custo de cada um |
| [docs/INVARIANTS.md](docs/INVARIANTS.md) | Regras de implementação que o código precisa preservar, onde vivem e o que quebra sem elas |
| [docs/REVIEW.md](docs/REVIEW.md) | Code review reverso do endpoint do Anexo A |
| [docs/AI_USAGE.md](docs/AI_USAGE.md) | Como a IA foi usada, onde errou e o que não foi delegado |

---

## Como rodar

**Pré-requisitos:** Docker com Compose (backend + banco). Para o painel: Node 26 (ver
[`frontend/.nvmrc`](frontend/.nvmrc)). Para rodar os testes do backend fora do Docker: JDK 21.

### 1. Backend + PostgreSQL

```bash
docker compose up -d --build
```

Sobe o PostgreSQL 16 (porta **5433** no host) e a API (porta **8080**). O Flyway aplica as migrações
na subida. Pronto quando `curl localhost:8080/actuator/health` responder com `"status":"UP"`.

- Swagger UI: <http://localhost:8080/swagger-ui.html>
- OpenAPI: <http://localhost:8080/v3/api-docs>

### 2. Cotação USD/BRL (necessária para operar em USD)

O banco nasce sem cotação, e operação em USD sem cotação vigente (até 24h) é bloqueada com `503`
(premissa em [SPEC.md](docs/SPEC.md)). Busque uma no provedor simulado:

```bash
curl -X POST localhost:8080/api/v1/fx-rates/refresh
```

Ou cadastre manualmente:

```bash
curl -X POST localhost:8080/api/v1/fx-rates -H 'Content-Type: application/json' \
  -d '{"baseCurrency":"USD","quoteCurrency":"BRL","rate":"5.4321"}'
```

Operações em BRL não dependem desse passo.

### 3. Painel do operador

```bash
cd frontend
npm ci
npm run dev        # http://localhost:5173 — /api é encaminhado para o backend em :8080
```

### 4. Testes

```bash
# a partir da raiz do repositório
(cd backend && ./mvnw verify)    # unitários + integração com PostgreSQL real (Testcontainers, exige Docker)
(cd frontend && npm run lint && npm test && npm run build)
```

A CI ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) roda os mesmos comandos em todo PR e falha
se algum teste de integração for pulado (por exemplo, por falta de Docker).

### Zerar o ambiente

```bash
docker compose down -v   # remove também o volume do banco
```

### Exemplo pela API

```bash
# 1. Cadastra o recebível
curl -X POST localhost:8080/api/v1/receivables -H 'Content-Type: application/json' \
  -d '{"assignorName":"Cedente Alfa","type":"DUPLICATA_MERCANTIL","faceValue":"100000.00","dueDate":"2027-12-31"}'

# 2. Liquida (repita o comando: mesma chave → 200 com a mesma liquidação, sem duplicar)
curl -i -X POST localhost:8080/api/v1/settlements -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 6f1c2a9e-0000-4000-8000-000000000001' \
  -d '{"receivableId":1,"paymentCurrency":"BRL"}'

# 3. Extrato
curl 'localhost:8080/api/v1/settlements?assignor=alfa&currency=BRL&page=0&size=20'
```

| Endpoint | Função |
|---|---|
| `POST /api/v1/simulations` | Simula o valor líquido (nada é persistido) |
| `POST /api/v1/receivables` · `GET /{id}` | Cadastra / consulta recebível |
| `POST /api/v1/settlements` | Liquida (header `Idempotency-Key` obrigatório): `201` criada, `200` replay |
| `GET /api/v1/settlements` · `GET /{id}` | Extrato filtrado e paginado / liquidação registrada |
| `POST /api/v1/fx-rates` · `POST /refresh` · `GET /latest` | Cotação manual / do provedor / vigente |

Erros seguem RFC 7807 (`application/problem+json`, `type` = `urn:srm:problem:<código>`): `400`
validação, `404`, `409` recebível já liquidado, `422` chave reutilizada com outro pedido, `503` sem
cotação vigente ou provedor fora.

---

## Stack e por quê

| Camada | Escolha | Por quê |
|---|---|---|
| Backend | **Java 21 + Spring Boot 4** | Tipagem forte, `BigDecimal` nativo para dinheiro, transações declarativas e ecossistema maduro (validação, OpenAPI, métricas) para domínio financeiro. |
| Banco | **PostgreSQL 16** | ACID, `NUMERIC` exato, `CHECK`/`UNIQUE`/triggers para garantir regras no próprio banco. |
| Migrações | **Flyway** | Schema versionado e revisável em PR; `ddl-auto: validate` impede divergência entre JPA e banco. |
| Persistência | **JPA** para escrita, **`JdbcClient` + SQL nativo** para o extrato | O ORM cuida do agregado com `@Version`; a consulta analítica fica legível e indexável em SQL. |
| Testes | **JUnit 5 + Testcontainers** | Concorrência, triggers e SQL nativo só são provados contra PostgreSQL real, não H2. |
| Frontend | **React 19 + Vite + TypeScript strict** | Tipos espelham o contrato; dinheiro é `string` decimal do começo ao fim. |
| Observabilidade | **Logs JSON (ECS) + Micrometer** | Nativos do Boot, sem agente extra; métricas de negócio em `/actuator/metrics`. |

Regras de precisão: `BigDecimal` com `MathContext.DECIMAL128` no cálculo, arredondamento **HALF_EVEN
com 2 casas só no resultado final**, nenhum `float`/`double` com dinheiro, inclusive no frontend.

---

## Arquitetura

### C4 — Nível 1: Contexto

```mermaid
flowchart LR
    operador(["👤 Operador da mesa<br/>simula e liquida recebíveis"])
    engine["<b>SRM Credit Engine</b><br/>precifica, liquida e<br/>registra de forma auditável"]
    fx["<b>Provedor de câmbio</b><br/>[sistema externo, simulado]<br/>cotação USD/BRL"]

    operador -- "usa (navegador)" --> engine
    engine -- "busca cotação<br/>(timeout + retry)" --> fx

    classDef person fill:#08427b,color:#fff,stroke:#052e56
    classDef system fill:#1168bd,color:#fff,stroke:#0b4884
    classDef external fill:#999,color:#fff,stroke:#6b6b6b
    class operador person
    class engine system
    class fx external
```

### C4 — Nível 2: Containers

```mermaid
flowchart TB
    operador(["👤 Operador"])

    subgraph engine["SRM Credit Engine"]
        spa["<b>Painel do operador</b><br/>[React + TypeScript, Vite]<br/>simulação ao digitar, liquidação,<br/>extrato paginado"]
        api["<b>API</b><br/>[Java 21, Spring Boot]<br/>precificação, liquidação idempotente,<br/>extrato, câmbio, métricas"]
        db[("<b>Banco</b><br/>[PostgreSQL 16]<br/>recebíveis, cotações,<br/>liquidações append-only")]
    end

    fx["<b>Provedor de câmbio</b><br/>[externo, simulado]"]

    operador -- "HTTPS" --> spa
    spa -- "JSON/REST<br/>Idempotency-Key" --> api
    api -- "JDBC<br/>transações ACID" --> db
    api -- "cotação sob demanda<br/>timeout 1s, 3 tentativas" --> fx

    classDef person fill:#08427b,color:#fff,stroke:#052e56
    classDef container fill:#438dd5,color:#fff,stroke:#2e6295
    classDef external fill:#999,color:#fff,stroke:#6b6b6b
    class operador person
    class spa,api,db container
    class fx external
```

O provedor de câmbio é chamado só no refresh da cotação, nunca durante uma liquidação: a liquidação
usa a cotação vigente já gravada. Assim a queda do provedor não deixa liquidação pela metade; só
bloqueia USD depois que a cotação gravada passa de 24h.

### Camadas do backend

```
backend/src/main/java/com/srm/credit_engine/
├── api/
│   ├── controller/  Um controller por recurso; cada endpoint chama um caso de uso
│   ├── dto/         Requests com Bean Validation (toCommand() converte para a aplicação)
│   ├── error/       RFC 7807 (GlobalExceptionHandler)
│   └── filter/      RequestIdFilter (correlação de logs)
├── application/
│   ├── usecase/     Um caso de uso por ação: liquidar, simular, cadastrar/consultar, extrato, câmbio
│   ├── service/     Colaboradores dos casos de uso: taxa vigente, refresh com timeout/retry,
│   │                chave de idempotência, hash do pedido, métricas e logs da liquidação
│   ├── dto/         Commands e Results
│   └── port/out/    Portas implementadas pela infraestrutura: repositórios, extrato, cotações
├── domain/
│   ├── pricing/     PricingEngine + Strategy por tipo de recebível + TermCalculator (vencimento → meses)
│   ├── model/       Receivable, Settlement, FxRate, enums
│   └── exception/   Erros de negócio, cada um com seu status HTTP
└── infrastructure/  Adaptadores das portas (JPA, SQL nativo do extrato, câmbio), configuração
```

Dependências apontam para dentro: `api → application → domain`, e `infrastructure` implementa as
portas de `application/port/out`. A aplicação não conhece JPA nem HTTP.

Novo tipo de recebível = uma classe `PricingStrategy` registrada; a fórmula
`VP = Face / (1 + base + spread)^meses` vive em um lugar só (`CompoundDiscountPricingStrategy`).

### Fluxo de liquidação

```mermaid
sequenceDiagram
    autonumber
    participant P as Painel
    participant C as SettlementController
    participant U as SettleReceivableUseCase
    participant M as Domínio
    participant R as Portas de saída
    participant D as PostgreSQL

    P->>C: POST /settlements + Idempotency-Key
    C->>U: execute(SettleCommand)
    U->>U: valida chave, moeda e hash do pedido (inválido → 400)
    Note over U,D: transação de escrita
    U->>R: SettlementRepository.findByIdempotencyKey
    R->>D: SELECT settlement
    alt chave já usada
        R-->>U: liquidação gravada
        U-->>C: replay se o pedido é o mesmo, senão IdempotencyConflict
        C-->>P: 200 (replay) ou 422
    else chave nova
        U->>R: ReceivableRepository.findById
        R->>D: SELECT receivable (com version)
        U->>M: Receivable.settle() (já liquidado → 409)
        U->>R: cotação USD/BRL vigente, só em USD (mais de 24h → 503)
        U->>M: PricingEngine.price (prazo em meses)
        U->>R: ReceivableRepository.update
        R->>D: UPDATE receivable SET status = SETTLED WHERE version = ?
        U->>M: Settlement.create (HALF_EVEN só no final)
        U->>R: SettlementRepository.add
        R->>D: INSERT settlement (UNIQUE receivable_id e chave)
        D-->>U: COMMIT
        U-->>C: SettlementOutcome (created)
        C-->>P: 201 Created + Location
    end
    Note over U,D: corrida perdida (version ou UNIQUE): rollback e releitura<br/>em nova transação → 200 replay, 422 ou 409
```

O caso de uso só conversa com o domínio e com as portas de `application/port/out`. Quem fala SQL são
os adaptadores de `infrastructure/persistence` (JPA para recebíveis e liquidações, JDBC para o
extrato), que implementam essas portas.

O `UPDATE` do recebível vem antes do `INSERT` da liquidação de propósito: ele é o ponto de disputa.
Com duas liquidações simultâneas do mesmo recebível, a segunda espera o commit da primeira no lock da
linha, afeta 0 linhas (a `version` mudou) e recebe `OptimisticLockingFailure`, sem chegar a gravar nada.

### Modelo de dados

```mermaid
erDiagram
    RECEIVABLES ||--o| SETTLEMENTS : "liquidado por (no máximo 1)"
    FX_RATES |o--o{ SETTLEMENTS : "cotação usada (só USD)"

    RECEIVABLES {
        bigserial id PK
        varchar assignor_name
        varchar receivable_type "DUPLICATA_MERCANTIL | CHEQUE_PRE_DATADO"
        numeric_19_2 face_value "> 0"
        date due_date
        varchar status "PENDING | SETTLED"
        bigint version "optimistic locking"
        timestamptz created_at
    }

    SETTLEMENTS {
        bigserial id PK
        bigint receivable_id FK "UNIQUE"
        varchar idempotency_key "UNIQUE"
        varchar request_hash "detecta chave reutilizada"
        varchar payment_currency "BRL | USD"
        integer term_months
        numeric_19_6 base_rate
        numeric_19_6 spread_rate
        bigint fx_rate_id FK "obrigatório se USD"
        numeric_19_6 fx_rate_used "1 em BRL"
        numeric_19_2 present_value_brl
        numeric_19_2 discount_amount_brl
        numeric_19_2 settled_amount
        timestamptz settled_at
    }

    FX_RATES {
        bigserial id PK
        varchar currency_pair "USD/BRL"
        varchar base_currency
        varchar quote_currency
        numeric_19_6 rate "> 0"
        timestamptz valid_from
        timestamptz created_at
    }
```

`settlements` é **append-only**: um trigger rejeita `UPDATE`, `DELETE` e `TRUNCATE`, inclusive fora da
aplicação. Cada linha guarda todos os insumos do cálculo (prazo, taxas, cotação por FK), então
qualquer liquidação pode ser recalculada e auditada. Migrações em
[`backend/src/main/resources/db/migration`](backend/src/main/resources/db/migration).

### Observabilidade

- Logs JSON (ECS) com `requestId` em todas as linhas (header `X-Request-Id`, gerado se ausente).
- `credit.settlement{outcome, currency}`: volume e latência por resultado (`created`, `replayed`,
  `already_settled`, `key_reused`, `fx_unavailable`, ...).
- `credit.fx.quote.attempts{result}` e `credit.fx.refresh{result}`: saúde do provedor de câmbio.

Consulta: `GET /actuator/metrics/credit.settlement?tag=outcome:created`.

---

## Git

**GitHub Flow:** `main` sempre verde e uma branch curta por bloco de trabalho
(`feature/`, `fix/`, `refactor/`, `docs/`, `chore/`), integrada por PR, com a CI rodando lint e testes em cada
um, e **merge commit**.

Por que serve a este contexto: um desenvolvedor, entrega curta e sem versões paralelas para manter.
Git Flow (develop/release/hotfix) seria burocracia sem benefício; trunk-based puro perderia o PR
como registro do porquê de cada mudança. O merge commit preserva os commits atômicos
([Conventional Commits](https://www.conventionalcommits.org/)) para quem for ler o histórico.
