# SPEC.md — SRM Credit Engine

## 1. Premissas Adotadas para Ambiguidades

1. **Unidade do prazo e regime de capitalização:**
   - O prazo da operação (`termMonths`) é expresso em **meses inteiros** (`integer >= 1`), com juros compostos mensais pela fórmula:
     `Valor Presente = Valor de Face / (1 + Taxa Base + Spread) ^ Prazo`
   - O operador informa a **data de vencimento**; o backend a converte em `termMonths` (`TermCalculator`):
     - **Meses de calendário** entre a data da operação e o vencimento, **arredondando para cima**: mês iniciado conta como mês cheio (45 dias → 2 meses; 2 meses e 1 dia → 3 meses). É a escolha conservadora para o fundo, que compra o risco; o custo recai sobre o cedente.
     - A **data da operação** vem do relógio do servidor no fuso `America/Sao_Paulo` (às 22h de Brasília ainda é "hoje", embora em UTC já seja amanhã). O cliente não escolhe a data de referência.
     - Vencimento igual ou anterior à data da operação é rejeitado.
     - Fim de mês segue o calendário do `java.time`: 31/01 + 1 mês = 28/02, logo 31/01 → 01/03 conta 2 meses.
   - **Simplificação consciente:** a prática de mercado é capitalização **pro rata** (`(1+i)^(dc/30)` em dias corridos ou `(1+i)^(du/252)` em dias úteis), sem arredondar o prazo. Não foi adotada para manter o expoente inteiro dos golden cases e o `BigDecimal.pow` exato; ver pergunta 1 e `DECISIONS.md`.
2. **Origem e valor da Taxa Base:**
   - A Taxa Base mensal (`baseRate`) é configurável por parâmetro da aplicação (`1,00% a.m.` = `0.01` por padrão, alinhado aos golden cases), representando o custo de oportunidade do fundo (proxy CDI/benchmark interno da mesa).
3. **Política de arredondamento e precisão numérica:**
   - **Aplicação (Java 21):** `BigDecimal` em toda a cadeia financeira e de taxas (`MathContext.DECIMAL128` nas divisões e potenciações intermediárias). Uso de `float`/`double` é proibido.
   - **Banco de dados (PostgreSQL):** `NUMERIC(19, 6)` para taxas (`base_rate`, `spread_rate`, `fx_rate`) e `NUMERIC(19, 2)` para valores monetários (`face_value`, `present_value_brl`, `discount_amount_brl`, `settled_amount`).
   - **Momento do arredondamento:** Nenhuma etapa intermediária da exponenciação ou divisão é arredondada para 2 casas. O arredondamento ocorre **apenas no resultado final** usando `RoundingMode.HALF_EVEN` (Banker's Rounding), escala `2`.
   - **Cross-currency (BRL → USD):** Primeiro calcula-se e arredonda-se o Valor Presente em BRL para 2 casas (`HALF_EVEN`), e em seguida divide-se esse valor já arredondado pela taxa de câmbio (`BRL/USD`), aplicando `HALF_EVEN` (escala `2`) no valor final em USD (conforme golden case C3).
4. **Taxa de câmbio vigente na liquidação:**
   - Utiliza-se a **cotação gravada mais recente já vigente** (`valid_from <= instante da liquidação`) no `Currency Engine`. A liquidação **nunca chama o provedor externo**: só lê o que está gravado.
   - A cotação precisa ter **no máximo 24h** (`app.fx.max-rate-age`, aproximando a PTAX diária). Sem cotação nesse intervalo, liquidação e simulação em USD retornam `503`; BRL não é afetado (resposta à pergunta 5).
   - A taxa usada (`fx_rate_used`) e a referência à cotação (`fx_rate_id`, FK para `fx_rates`) são gravadas no registro imutável da liquidação. Em BRL, `fx_rate_used = 1` e não há referência.
5. **Escopo de liquidação e semântica de Idempotência:**
   - Cada recebível é liquidado **integralmente** uma única vez (`PENDING` → `SETTLED`). Liquidações parciais estão fora do escopo do MVP.
   - O endpoint `POST /api/v1/settlements` exige o header `Idempotency-Key` (UUID/string única por intenção de operação).
   - **Mesma `Idempotency-Key` + mesmo payload (hash SHA-256):** retorna a resposta original (`200 OK`) sem reprocessar nem duplicar registro.
   - **Mesma `Idempotency-Key` + payload divergente:** rejeita com `422 Unprocessable Content`, como recomenda o draft IETF do header `Idempotency-Key`. O `409` fica reservado a conflito de estado do recurso.
   - **Requisições simultâneas com a mesma chave** (duplo clique): apenas uma grava; a outra recebe a mesma liquidação (replay).
   - **Recebível já `SETTLED` com nova `Idempotency-Key`:** rejeita com `409 Conflict` (protegido por `status` + `@Version` / Optimistic Locking).
6. **Moeda do recebível:**
   - O valor de face é sempre em **BRL**; a moeda informada é apenas a **de pagamento**. USD é obtido convertendo o valor presente em BRL (premissa 3).

## 2. Perguntas ao Negócio (Cenário Real)

1. Quando um título vence em dia não útil ou possui prazo quebrado (ex.: 45 dias), a mesa utiliza convenção `DU/252` (dias úteis) ou `DC/30` (dias corridos pro-rata)?
2. A taxa de câmbio na liquidação cross-currency deve ser travada no momento da cotação/aprovação da mesa (quote lock com TTL de X segundos) ou capturada no instante da efetivação?
3. Há incidência de IOF, taxa de estruturação ou tarifa fixa por borderô/lote além do deságio percentual?
4. Um cedente pode ter limite de crédito/concentração no FIDC que bloqueie a liquidação caso o valor exceda o teto do regulamento?
5. Em caso de falha na integração com o provedor externo de câmbio, a mesa prefere fallback para a última cotação válida dentro de uma janela de tolerância (ex.: 15 min) ou bloqueio imediato da liquidação?
   - **Decidido no MVP:** a liquidação usa a última cotação gravada se ela tiver até 24h; depois disso, USD fica bloqueado (`503`) até uma nova cotação. A janela é configurável, então a resposta real da mesa vira só um ajuste de parâmetro (premissa 4).

## 3. Critérios de Aceite

- **Corretude matemática:** 100% dos Golden Cases (C1, C2 e C3) reproduzidos ao centavo em testes automatizados.
- **Integridade e Concorrência:** Nenhuma liquidação duplicada sob requisições repetidas (`Idempotency-Key`) ou concorrentes simultâneas sobre o mesmo recebível (`Optimistic Locking`).
- **Imutabilidade:** Nenhum endpoint de `PUT`, `PATCH` ou `DELETE` existe para `settlements`; registros de liquidação são append-only.
- **Usabilidade:** Operador vê a simulação atualizar enquanto digita (requisição 300 ms após a última tecla; resposta desatualizada é descartada), liquida um recebível sem risco de duplicar em duplo clique ou retry e filtra o extrato por período, cedente e moeda sem erro silencioso.
- **Segurança e Validação:** Entradas inválidas (valores `<= 0`, vencimento igual ou anterior à data da operação, moeda não suportada, header `Idempotency-Key` ausente) retornam `400 Bad Request` padronizado (RFC 7807 Problem Details). Erros de negócio têm status próprio: `404`, `409`, `422`, `503`; nenhum vira `500` nem `200`.
