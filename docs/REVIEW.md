# REVIEW.md — Code review do endpoint de liquidação (Anexo A)

> **Veredito: Request changes — bloqueante.** O endpoint movimenta dinheiro e hoje pode (a) liquidar o mesmo recebível mais de uma vez, (b) pagar cerca de 2,5% do valor correto, (c) aceitar SQL arbitrário e (d) responder `200 OK` quando nada foi gravado. Não é um caso de ajustes pontuais: a correção exige transação, idempotência e um motor de cálculo testado.

Os números abaixo foram **medidos** executando a fórmula do anexo em Node.js, não estimados.

## Escala de severidade

| Nível | Critério |
|---|---|
| 🔴 Crítico | Perda financeira direta, liquidação duplicada ou comprometimento de segurança. Bloqueia o merge. |
| 🟠 Alto | Valor incorreto em parte dos casos, ou perda de auditabilidade. Bloqueia o merge. |
| 🟡 Médio | Falha de robustez ou de contrato da API. Corrigir neste PR. |
| ⚪ Baixo | Manutenibilidade e operação. Pode ir para um PR seguinte. |

---

## 🔴 1. Liquidação duplicada: sem idempotência, sem checagem de status, sem controle de concorrência

**Onde:** o fluxo inteiro. Nenhuma linha verifica se o recebível já foi liquidado.

**Problema:** o `UPDATE ... SET status = 'SETTLED'` é incondicional e não há `WHERE status = 'PENDING'`. Qualquer repetição da requisição gera uma nova linha em `settlements`:
- duplo clique do operador;
- retry automático do cliente ou do load balancer;
- timeout do cliente com o servidor ainda processando (ver item 3, que faz requisições ficarem penduradas).

Duas requisições concorrentes também passam juntas, porque não há lock nem versão.

**Impacto em produção:** o cedente recebe duas vezes. É exatamente o incidente do Anexo B. O dinheiro já saiu e a recuperação depende de cobrança junto ao cedente.

**Correção:**
1. Exigir o header `Idempotency-Key`. Com a mesma chave e o mesmo payload, devolver a liquidação original. Com a mesma chave e um payload diferente, responder `409 Conflict`.
2. Fazer a transição de estado condicional e atômica, por exemplo `UPDATE receivables SET status='SETTLED', version=version+1 WHERE id=$1 AND status='PENDING' AND version=$2`, e tratar 0 linhas afetadas como conflito (`409`). Isso é o optimistic locking.
3. Usar o banco como última barreira: `UNIQUE (receivable_id)` e `UNIQUE (idempotency_key)` em `settlements`. Mesmo um bug futuro na aplicação não consegue gravar uma segunda liquidação.

## 🔴 2. Sem transação, com erro engolido: estado parcial e `200 OK` mentiroso

**Onde:** o bloco `try { INSERT; UPDATE } catch (e) { /* segue o jogo */ }` e o `res.status(200)` fora dele.

**Problema:**
- O `INSERT` e o `UPDATE` são comandos independentes, sem `BEGIN/COMMIT`.
- Se o `UPDATE` falhar, a liquidação fica gravada com o recebível ainda `PENDING`. Isso **reabre a porta para uma segunda liquidação**, o que agrava o item 1.
- Se o `INSERT` falhar (constraint, rede, deadlock), o `catch` vazio engole o erro e o cliente recebe `200 {ok: true, amount}`. O operador acredita que liquidou, e nada foi registrado.

**Impacto:** quebra do ACID que o desafio exige ("nenhuma liquidação fica pela metade"). Há divergência entre o que a mesa acredita ter pago e o que o sistema registrou, sem nenhum log para investigar. Erro respondido com `200` é um anti-padrão explícito do enunciado (§12).

**Correção:** os dois comandos dentro de uma única transação, com rollback em qualquer falha. Nada de `catch` vazio: o erro se propaga para um handler global que responde 4xx/5xx com corpo padronizado (RFC 7807) e gera log com contexto (`receivableId`, `idempotencyKey`).

## 🔴 3. SQL injection em todas as queries

**Onde:** `` `... WHERE id = ${receivableId}` `` e o `INSERT`/`UPDATE` com `${currency}` interpolado.

**Problema:** `receivableId` e `currency` vêm direto do `req.body`. Um `receivableId` como `0 OR 1=1` ou um `currency` como `BRL'); UPDATE receivables SET status='PENDING'; --` executam SQL arbitrário.

**Impacto:**
- Leitura e alteração de qualquer dado do fundo.
- Possibilidade de "reabrir" recebíveis para liquidá-los de novo, o que combina com o item 1.
- Incidente de segurança reportável.

**Correção:** queries parametrizadas (`$1`, `$2`) ou query builder, além de validação de schema na entrada: `receivableId` inteiro positivo e `currency ∈ {BRL, USD}`. Em CI, uma regra de lint/SAST que proíba template string em chamadas de `db.query`.

## 🔴 4. Unidades de taxa erradas: o motor paga cerca de 2,5% do valor correto

**Onde:** `const BASE_RATE = 1.0` e `spread = 1.5 / 2.5`, somados a `1` em `Math.pow(1 + BASE_RATE + spread, term)`.

**Problema:** as taxas estão em **percentual** (1,0 = 1%), mas a fórmula espera **fração** (0,01). O fator vira `(1 + 1 + 1,5)^3 = 3,5^3` em vez de `1,025^3`.

**Impacto medido nos golden cases:**

| Caso | Esperado | Código do Anexo A |
|---|---:|---:|
| C1 Duplicata, R$ 100.000, 3 meses | R$ 92.859,94 | **R$ 2.332,36** |
| C2 Cheque, R$ 25.000, 2 meses | R$ 23.337,77 | **R$ 1.234,57** |
| C3 Duplicata em USD | US$ 17.094,67 | **US$ 429,37** |

Cada liquidação paga ao cedente uma fração mínima do valor justo. O sistema fica inutilizável e expõe o fundo a risco jurídico com os cedentes. O teste dos golden cases pegaria isso no primeiro build, o que mostra que **não há teste nenhum** no PR.

**Correção:**
- Taxas como fração decimal: base `0.01`; spreads `0.015` e `0.025`.
- Taxa base vinda de configuração, não de uma constante mágica.
- Spread por tipo encapsulado (padrão Strategy).
- Teste automatizado com C1–C3 obrigatório no pipeline.

## 🟠 5. Aritmética de ponto flutuante e arredondamento não determinístico

**Onde:** `number` (IEEE-754 double) em todo o cálculo; `Math.pow`; `finalAmount.toFixed(2)`.

**Problema:**
- `double` não representa centavos com exatidão: `0.1 + 0.2 = 0.30000000000000004`.
- `toFixed` arredonda sobre a representação binária e não aplica nenhuma política definida: `(2.675).toFixed(2) = "2.67"` (o esperado em half-even é `2.68`) e `(1.005).toFixed(2) = "1.00"`.
- O valor gravado é o resultado de `toFixed` em texto, interpolado no SQL. A coluna do banco provavelmente também não é `NUMERIC`.

**Ponto importante:** corrigidas só as unidades do item 4, o `double` acerta os três golden cases (`92859.94`, `17094.67`). Os golden cases **não detectam** este defeito. Ele aparece em valores na fronteira de meio centavo e no acúmulo de operações. É por isso que a regra precisa ser de tipo, não de teste.

**Impacto:** diferenças de centavo entre o sistema, a contabilidade e o extrato do cedente, sem reprodutibilidade. Num FIDC, isso gera conciliação manual e questionamento de auditoria. Uso de float para dinheiro é anti-padrão eliminatório no desafio.

**Correção:**
- Tipo decimal na aplicação (`decimal.js`/`big.js` em TS; `BigDecimal` em Java) e `NUMERIC(19,2)` no banco para valores (`NUMERIC(19,6)` para taxas).
- Arredondamento **HALF_EVEN, 2 casas, apenas no resultado final**.

## 🟠 6. Moeda de pagamento não validada

**Onde:** `if (currency === "USD") { ... }` e `'${currency}'` no `INSERT`.

**Problema:** qualquer valor diferente de `"USD"` cai no caminho BRL, mas é gravado com o rótulo recebido:
- `"usd"` (minúsculo) liquida o valor em reais e grava `usd`;
- `"EUR"` grava um valor em BRL rotulado como euro;
- `undefined` grava `'undefined'`.

**Impacto:** registro de liquidação com moeda errada. O pagamento sai na moeda ou no valor incorretos, e relatórios por moeda ficam corrompidos.

**Correção:** validar contra um enum fechado (`BRL`, `USD`) e rejeitar com `400` qualquer outro valor. Normalizar caixa só se o contrato da API permitir, e documentar essa decisão.

## 🟠 7. Câmbio sem vigência, sem registro e convertido na ordem errada

**Onde:** `fxService.getLatestRate("USD")` e `presentValue / rate`.

**Problemas:**
- **Qual taxa?** "Latest" não tem referência temporal. A taxa usada depende de quando a chamada acontece, não de uma regra de negócio (data da operação? cotação travada?). Dois retries podem liquidar com taxas diferentes.
- **Direção implícita:** `getLatestRate("USD")` não deixa claro se é BRL por USD ou o inverso. Uma inversão divide por 0,184 em vez de 5,43.
- **Não auditável:** a taxa usada não é gravada na liquidação. É impossível reconstruir depois o valor pago.
- **Ordem de arredondamento:** converte o VP em BRL *não arredondado*. A premissa da mesa (golden case C3) é converter o BRL **já arredondado**. Hoje coincide em C3, mas diverge em valores de fronteira.
- **Sem timeout e sem tratamento de falha:** se o provedor travar, a requisição fica pendurada, o cliente estoura o timeout e faz retry, o que leva ao item 1.

**Correção:** buscar a taxa vigente por par explícito (`USD/BRL`) e instante de referência definido pelo servidor, com timeout e retry limitado (só leitura). Gravar na liquidação o `fx_rate_id`, o valor da taxa e a sua vigência. Se não houver taxa válida, responder `503` em vez de liquidar com taxa velha em silêncio.

## 🟠 8. Registro de liquidação não é auditável nem imutável

**Onde:** o `INSERT` grava só `receivable_id, amount, currency`.

**Problema:** faltam a taxa base, o spread, o valor presente em BRL, o deságio, a taxa de câmbio usada, o timestamp, a chave de idempotência e o operador. Nada impede `UPDATE`/`DELETE` posteriores na tabela.

**Impacto:** não é possível responder a "por que este cedente recebeu este valor?". O requisito de auditabilidade do desafio (§4.1.4) não é atendido.

**Correção:** gravar todos os insumos e resultados do cálculo na própria linha da liquidação (append-only), sem endpoint de alteração. Bloquear `UPDATE`/`DELETE` também no banco (trigger ou permissões), porque a regra precisa valer mesmo fora da aplicação.

## 🟡 9. Recebível inexistente e entrada inválida derrubam a requisição

**Onde:** `receivable.type` com `receivable` possivelmente `undefined`; ausência de validação do `req.body`.

**Problema:** um ID inexistente gera `TypeError` fora do `try`. Em Express 4, a rejeição de um handler `async` não chega ao middleware de erro: a requisição fica sem resposta até o timeout, o que de novo alimenta retries. Um `term` nulo ou negativo produz `Infinity`/`NaN`, e esse valor chega até o `INSERT`.

**Correção:** validação de schema na borda (`400`), `404` para recebível inexistente, e um wrapper ou framework que encaminhe exceções assíncronas ao handler global.

## 🟡 10. Tipo de recebível desconhecido é precificado como cheque em silêncio

**Onde:** `receivable.type === "DUPLICATA" ? 1.5 : 2.5`.

**Problema:** qualquer tipo novo ou com grafia diferente (`"DUPLICATA_MERCANTIL"`, `"duplicata"`) recebe o spread de cheque. Não há falha explícita.

**Correção:** um mapa explícito tipo → estratégia, que **lance erro** para tipo não suportado. Incluir um novo tipo passa a ser uma classe nova, não um ramo de ternário.

## 🟡 11. Semântica HTTP incorreta

**Problema:**
- `200 OK` para a criação de um recurso.
- O corpo `{ok: true}` não tem o ID da liquidação.
- O `amount` vem como string sem moeda.
- Não há `Location`.

O cliente não consegue consultar nem conciliar a operação.

**Correção:**
- `201 Created` com `Location: /settlements/{id}` e o corpo da liquidação: valores, moeda, taxa usada e timestamp.
- `200` no replay idempotente.
- `409` para conflito, `400`/`404`/`503` conforme o caso.

## ⚪ 12. Operação e manutenibilidade

- **Lógica de negócio no controller:** cálculo, câmbio e persistência no mesmo handler. Não dá para testar o cálculo isoladamente.
- **`SELECT *`:** acopla o código ao schema e traz colunas desnecessárias.
- **Sem logs estruturados e sem métricas:** no incidente do Anexo B, não haveria como responder "quantas liquidações duplicadas, de quais cedentes, desde quando".
- **Sem autenticação/autorização visível:** qualquer cliente que alcance a rota liquida recebíveis. Também não há registro de *quem* liquidou.

---

## Prevenção sistêmica

Corrigir este endpoint não basta. O PR chegou à produção sem nenhum teste e com quatro defeitos críticos, o que é uma falha de processo. Propostas, pensadas para não travar o time:

1. **Golden cases como gate de CI:** qualquer mudança no motor de precificação roda C1–C3 e testes de arredondamento. Cobre o item 4 e regressões futuras.
2. **Banco como última linha de defesa:** `UNIQUE (receivable_id)`, `UNIQUE (idempotency_key)`, `NUMERIC` e `CHECK` de moeda e valores, com trigger de imutabilidade. Restrições declarativas pegam o bug que o review deixou passar.
3. **Lint/SAST no pipeline:** proibir template string em `db.query` (SQL injection) e proibir `number`/`toFixed` em módulos monetários (regra de lint ou tipo `Money` obrigatório).
4. **Checklist curto para PRs que movimentam dinheiro** (5 itens, não um formulário): transação? idempotência? tipo decimal? taxa e insumos auditados? teste de concorrência ou retry? Exige um revisor com contexto de domínio.
5. **Código gerado por IA segue o mesmo padrão:** ele entra com testes e com a descrição do porquê. "Mergeado às pressas numa sexta-feira" é o problema real, e a ferramenta só o amplificou.

## Como este repositório trata cada ponto

| Item | Onde está a correção neste projeto |
|---|---|
| 1 Duplicidade | `Idempotency-Key` + hash do payload em `SettleReceivableUseCase`; `UNIQUE` em `settlements`; optimistic locking com `@Version` (bloco B3b) |
| 2 Transação | `@Transactional` no caso de uso; sem `catch` vazio; `GlobalExceptionHandler` |
| 3 SQL injection | JPA/Spring Data com parâmetros; extrato com `JdbcClient` e binds |
| 4 Unidades | `app.pricing.default-base-rate: 0.01`; spreads `0.015`/`0.025` nas strategies; `PricingEngineGoldenCasesTest` |
| 5 Float | `BigDecimal` + `MathContext.DECIMAL128`, `HALF_EVEN` só no final; `NUMERIC(19,2)/(19,6)` |
| 6 Moeda | Enum `CurrencyCode`; `CHECK (payment_currency IN ('BRL','USD'))` |
| 7 Câmbio | `fx_rates` com `valid_from`; taxa gravada em `fx_rate_used`; instante definido pelo relógio do servidor |
| 8 Auditoria | Liquidação com todos os insumos, colunas `updatable = false` (trigger no banco: bloco B3a) |
| 9–11 | Validação, Problem Details e status semânticos (blocos B3c e B4a) |
