# DECISIONS.md — Decisões, simplificações e cortes

Cada item diz **o que** foi decidido, **por que**, **quanto custa** e **quando revisitar**. As premissas
de negócio por trás de algumas delas estão em [SPEC.md](SPEC.md).

Orçamento: ~10h, nível Sênior. A ordem de prioridade seguiu o peso da rubrica: corretude financeira e
integridade da liquidação primeiro; documentação e revisão protegidas; o resto cortado com motivo.

---

## 1. Domínio

### 1.1 Prazo em meses inteiros, arredondado para cima
- **Decisão:** o operador informa o vencimento; o backend conta meses de calendário até ele, no fuso
  `America/Sao_Paulo`, e mês iniciado conta como mês cheio (45 dias → 2 meses).
- **Por quê:** mantém o expoente inteiro dos golden cases (`BigDecimal.pow` exato) e é a escolha
  conservadora para o fundo, que compra o risco.
- **Custo:** diverge da prática de mercado (pro rata `DC/30` ou `DU/252`). Em prazo quebrado, o cedente
  recebe menos do que receberia pro rata.
- **Revisitar:** quando o negócio responder a pergunta 1 do SPEC. A mudança fica no `TermCalculator` e no
  expoente da `CompoundDiscountPricingStrategy`.

### 1.2 Recebível sempre denominado em BRL
- **Decisão:** a moeda é só **de pagamento**. O valor de face é sempre BRL; USD é conversão no final.
- **Por quê:** é o que os golden cases descrevem. O código original aceitava um recebível "em USD" e o
  precificava como BRL, em silêncio.
- **Custo:** título originalmente em moeda estrangeira não é suportado.

### 1.3 Taxa base única e configurável
- `app.pricing.default-base-rate` (1% a.m.). Não há curva por prazo nem histórico de taxa base: a
  liquidação grava a taxa usada (`base_rate`), o que basta para auditoria.

### 1.4 Câmbio: liquidação nunca chama o provedor
- **Decisão:** a liquidação usa a cotação **já gravada** mais recente. Se ela tiver mais de **24h**
  (`app.fx.max-rate-age`), USD é bloqueado com `503`; BRL segue normal. O provedor (simulado) só é
  chamado no refresh, com timeout de 1s e 3 tentativas com backoff linear, **retry apenas na leitura**;
  a cotação é gravada uma vez.
- **Por quê:** responde à pergunta do desafio sobre o provedor cair no meio da liquidação: não há chamada
  externa dentro da transação, então ela nunca fica pela metade nem segura conexão esperando rede.
  Bloquear é mais seguro que liquidar com cotação velha sem a mesa saber.
- **Custo:** alguém precisa atualizar a cotação (refresh manual, não agendado). 24h é uma aproximação
  da PTAX diária, não uma regra da mesa.
- **Revisitar:** pergunta 5 do SPEC (tolerância da mesa) e um `@Scheduled` para o refresh.

### 1.5 Idempotência: a liquidação é o próprio registro
- **Decisão:** `settlements.idempotency_key UNIQUE` + `request_hash`. Mesma chave e mesmo pedido →
  `200` com a liquidação original; mesma chave e pedido diferente → `422`; recebível já liquidado com
  outra chave → `409`. Chave com até 128 caracteres.
- **Por quê:** a garantia é atômica (constraint do banco, mesma transação da liquidação). A tabela
  `idempotency_keys` original duplicava essa garantia e guardava um corpo de resposta nunca lido;
  foi removida na V2.
- **Custo:** respostas de erro não ficam em cache: um retry de um `409` reprocessa a validação. Como
  erro não tem efeito colateral, o resultado é o mesmo.

### 1.6 Concorrência: optimistic locking
- **Decisão:** `@Version` no recebível + `UNIQUE(receivable_id)` como última barreira. Quem perde a
  corrida tem a transação desfeita e o resultado é decidido relendo o banco numa transação nova
  (replay, `422` ou `409`). Provado por teste com duas threads contra PostgreSQL real.
- **Alternativa descartada:** `SELECT ... FOR UPDATE` (o código original). Também correto, mas
  serializa e esconde o conflito; o desafio pede optimistic locking com teste.
- **Custo:** sem retry automático no servidor; o cliente (o painel) reenvia com a mesma chave.

### 1.7 Imutabilidade garantida no banco
- Trigger rejeita `UPDATE`, `DELETE` e `TRUNCATE` em `settlements`, valendo inclusive para quem acessa o
  banco fora da aplicação. Correção de liquidação errada seria um lançamento de estorno (não implementado).

---

## 2. Arquitetura e código

| Decisão | Por quê | Custo / quando revisitar |
|---|---|---|
| Casos de uso dependem das entidades JPA (sem repositórios de domínio + mapeadores) | Para este tamanho seria uma camada vazia, que o próprio desafio aponta como problema | Trocar o ORM afeta a camada de aplicação. Revisitar se surgir um segundo mecanismo de persistência |
| Strategy por tipo de recebível; porta/adaptador só no câmbio | Novo tipo = uma classe. Câmbio é a única integração externa a isolar | — |
| Extrato em SQL nativo (`JdbcClient`) com índices compostos (V3) | Consulta analítica legível, parametrizada e indexável; fora do ORM | SQL mais verboso que Specifications |
| Paginação por `OFFSET` | Simples e suficiente para o volume do case | Degrada em páginas profundas. Em escala: keyset em `(settled_at, id)`, que o índice já suporta |
| Busca de cedente por `ILIKE '%x%'` (curingas escapados) | Atende "contém", sem dependência extra | Não usa índice. Em escala: `pg_trgm` com índice GIN |
| Exceções de domínio mapeadas para RFC 7807; `IllegalArgumentException` → `400` | Nenhum erro de negócio vira `500`; contrato estável pelo `type` | Uma validação genérica no domínio vira `400`; aceitável porque só regras de entrada a lançam |
| Sem Lombok | Records do Java 21 cobrem DTOs; menos mágica para explicar | Entidades JPA com getters escritos |

---

## 3. Operação

| Decisão | Por quê | Custo / quando revisitar |
|---|---|---|
| Logs JSON (ECS) também em desenvolvimento | Mesmo formato em todo lugar; `requestId` e campos pesquisáveis | Menos legível no terminal |
| Métricas Micrometer em `/actuator/metrics`, sem Prometheus nem tracing | Mostra as métricas de negócio sem infraestrutura extra | Sem histórico nem dashboard; o registro de Prometheus/OTLP é uma dependência a mais |
| Lint = `javac -Xlint:all` com warning como erro | Sem plugin novo; pega o que importa em Java (casts, deprecations, raw types) | Não padroniza formatação. Checkstyle/Spotless se o time crescer |
| Actions fixadas por tag (`@v4`), não por SHA | Legibilidade num repositório de avaliação | Risco de supply chain; em produção, fixar por SHA |
| CI falha se algum teste de integração for pulado | Testcontainers pula sem Docker; teste pulado não pode passar em silêncio | — |

---

## 4. Frontend

| Decisão | Por quê | Custo / quando revisitar |
|---|---|---|
| Fora do docker-compose | O compose cobre app + banco, que é o requisito; o painel roda com `npm run dev` | Um comando a mais para subir tudo |
| Sem biblioteca de UI nem de estado/fetch | Duas telas; o risco está na lógica (debounce, cancelamento, idempotência), não em componentes | CSS escrito à mão |
| Tipos espelhados à mão, não gerados do OpenAPI | Poucos endpoints; evita um passo de build | Pode divergir do backend. Revisitar com mais endpoints |
| Testes só da lógica, em TS puro, sem testes de componente | A lógica crítica fica fora do React e é testada com timers falsos e API simulada; sem jsdom nem testing-library | A tela em si foi verificada manualmente, não por teste automatizado |
| Node 26 (Active LTS) | Exigência do Vite atual; o Node 20 local não atendia | — |
| Mensagens de `400` do backend exibidas como vêm (inglês) | Traduzir exigiria mapear texto livre | Mensagens mistas PT/EN na tela |

---

## 5. Testes

- **Dublês em memória substituídos por integração com PostgreSQL real** na liquidação. Um dublê antigo
  sobrescrevia o `PricingEngine` e devolvia um spread que não existe em produção (ver
  [AI_USAGE.md](AI_USAGE.md)); além disso, dublê não prova atomicidade, trigger nem constraint.
- Testes de mutação manuais nos pontos críticos (escape do `LIKE`, cancelamento por timeout, guarda de
  resposta fora de ordem, proteção contra duplo clique): o teste precisa falhar quando a proteção é removida.

---

## 6. Cortes deliberados

| Corte | Motivo |
|---|---|
| Lote de recebíveis (borderô) | Opcional; a liquidação unitária bem feita é a base do lote |
| Liquidação parcial | Fora do MVP (SPEC §1.5) |
| Circuit breaker | Timeout + retry atendem o requisito; com a liquidação desacoplada do provedor, o breaker protegeria só o refresh manual |
| Autenticação e autorização | API interna de case; sem login o foco fica no domínio. Em produção: OIDC e trilha de quem liquidou |
| Moedas além de BRL/USD | `CurrencyCode` + `PricingEngine` concentram o ponto de extensão |
| Estorno de liquidação | A imutabilidade exige um lançamento novo; não pedido |
| Itens Staff (ADRs, design para 1M tx/min, EDA, post-mortem do Anexo B) | Fora do nível-alvo; ver o parágrafo abaixo |

### Se o volume fosse de alta escala

O gargalo seria a escrita da liquidação. O caminho natural: particionar `settlements` por período,
manter a idempotência com a chave **dentro** da mesma transação (ou num armazenamento com escrita
condicional, se a liquidação virasse assíncrona), extrato servido de uma réplica de leitura com
paginação keyset, e o câmbio publicado como evento em vez de lido sob demanda. Nada disso se justifica
no volume do case.
