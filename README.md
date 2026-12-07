```
+-----------------------------------------------------------------------+
|                       FRONTEND (React + TS)                           |
|  [Painel do Operador: simulação em tempo real]  [Extrato / Histórico] |
+-----------------------------------+-----------------------------------+
                                    | REST (JSON) + Idempotency-Key
                                    v
+-----------------------------------------------------------------------+
|                    BACKEND (Java 21 + Spring Boot)                    |
|                                                                       |
|  +-----------------------------------------------------------------+  |
|  | API / Web Layer (Controllers, DTOs, ExceptionHandler, OpenAPI)  |  |
|  +--------------------------------+--------------------------------+  |
|                                   |                                   |
|                                   v                                   |
|  +-----------------------------------------------------------------+  |
|  | Application Layer (Use Cases: Simular, Liquidar, Consultar)     |  |
|  +--------+-------------------------+------------------------+-----+  |
|           |                         |                        |        |
|           v                         v                        v        |
|  +-----------------+     +-----------------------+   +--------------+ |
|  | Pricing Engine  |     | FX Port / Adapter     |   | Audit / Tx   | |
|  | (Strategy:      |     | (Taxa vigente +       |   | (ACID +      | |
|  |  Duplicata,     |     |  resiliência/timeout) |   |  Idempotência| |
|  |  Cheque, etc.)  |     +-----------+-----------+   |  + @Version) | |
|  +-----------------+                 |               +-------+------+ |
+--------------------------------------+-----------------------+-------+
                                       |                       |
                                       v                       v
                          [FX Rate Store / Mock]    [PostgreSQL (ACID)]
                                                    - receivables
                                                    - fx_rates
                                                    - settlements (imutável)
                                                    - idempotency_keys
```

```
Cliente (React)           API Liquidação            PostgreSQL (Transação ACID)
     |                          |                             |
     |-- POST /settlements ---->|                             |
     |   (Idempotency-Key)      |-- 1. Verifica chave ------->|
     |                          |   (se já existe, retorna)  |
     |                          |-- 2. Busca receivable ----->|
     |                          |   (com controle de versão)  |
     |                          |-- 3. Busca taxa FX vigente ->|
     |                          |-- 4. Calcula PV + conversão |
     |                          |-- 5. INSERT settlement ---->| (imutável)
     |                          |-- 6. UPDATE receivable ---->| (SETTLED + version++)
     |                          |-- 7. Salva idempotency ---->|
     |<-- 201 Created / 200 OK --|<------- COMMIT -------------|
```

```
srm-credit-engine/
├── docs/
│   ├── SPEC.md                 # Premissas das ambiguidades, perguntas ao negócio, precisão, aceite
│   ├── DECISIONS.md            # Cortes, simplificações e justificativas (incl. AWS/Datadog)
│   ├── REVIEW.md               # Code review reverso do Anexo A
│   └── AI_USAGE.md             # Prompts estratégicos, erro real da IA e o que não foi delegado
├── backend/
│   └── src/main/java/com/srm/credit_engine/
│       ├── api/                # Controllers, Request/Response DTOs, GlobalExceptionHandler
│       ├── application/        # Casos de uso (SimulateReceivableUseCase, SettleReceivableUseCase, StatementQueryUseCase)
│       ├── domain/
│       │   ├── model/          # Receivable, Settlement, FxRate, IdempotencyRecord
│       │   ├── pricing/        # PricingStrategy + implementações (Duplicata, Cheque) + PricingEngine
│       │   └── fx/             # FxRateProvider (interface/porta)
│       ├── infrastructure/
│       │   ├── persistence/    # JPA entities, repositories, JDBC/query do extrato
│       │   └── fx/             # Implementação local/mock + timeout/retry simples
│       └── observability/      # MDC/logs estruturados + métricas (ex.: Micrometer/Datadog tags)
├── frontend/
│   └── src/
│       ├── features/
│       │   ├── operator/       # Painel de entrada + simulação em tempo real + ação de liquidação
│       │   └── statement/      # Listagem/filtro de transações e extrato
│       ├── services/           # Cliente HTTP + geração/envio de Idempotency-Key
│       └── types/              # Contratos TypeScript alinhados à API
├── docker-compose.yml          # PostgreSQL + Backend + Frontend (ou Postgres + apps)
└── README.md
```