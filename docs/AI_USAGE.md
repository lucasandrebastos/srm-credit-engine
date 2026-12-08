# AI_USAGE.md — Como a IA foi usada

Ferramenta: **Claude Code** (agente com acesso ao repositório, ao terminal e a um navegador), usado
como par de programação com papel de tech lead. A IA escreveu a maior parte do código e dos testes;
eu defini as regras do processo, decidi as premissas de negócio, li todos os diffs e aprovei cada
commit, push e merge.

---

## 1. Specs e prompts estratégicos

### O contrato de trabalho: `CLAUDE.md`

Antes de qualquer código, escrevi um `CLAUDE.md` (versionado na raiz) que a ferramenta carrega em toda
sessão. Ele define o papel e, principalmente, os limites. Trechos:

> Atue como um Senior Software Engineer / Tech Lead [...] como mentor técnico. Não seja apenas um executor de tarefas.

> Não adicione complexidade desnecessária para demonstrar conhecimento.

> Mantenha um único bloco de execução ativo por vez. Não avance automaticamente para o próximo bloco sem validação e confirmação.

> Nunca afirme que um teste passou sem executá-lo.

Na prática, isso virou o fluxo de todo o projeto: a IA propõe um bloco pequeno (objetivo, arquivos,
testes, critério de aceite), eu confirmo, ela implementa e reporta o que rodou e o resultado, e só
então eu aprovo o commit. Push e merge também só com a minha autorização.

### O plano

O primeiro pedido foi um diagnóstico do repositório e um plano para ~10h, priorizado pelos pesos da
rubrica. O plano aprovado tinha:

- uma tabela de problemas encontrados no código existente, cada um com evidência (arquivo e trecho);
- uma matriz de requisitos (obrigatório / recomendado / opcional) com critério de aceite;
- a ordem de corte caso o orçamento estourasse, e o que **não** cortar (review, concorrência, docs);
- uma branch e os commits esperados para cada bloco.

### Decisões de negócio como perguntas, não como código

Quando havia ambiguidade de regra, a instrução era perguntar antes de implementar, com as alternativas
e os trade-offs. Exemplos:

- **Vencimento → prazo:** a IA apresentou as alternativas de conversão, incluindo a prática de mercado
  (pro rata). Eu escolhi meses inteiros arredondados para cima, no fuso de São Paulo (SPEC §1.1).
- **Escopo do frontend:** escolhi a versão enxuta: duas telas, sem biblioteca de UI, fora do compose,
  testes só na lógica. Também decidi atualizar o Node em vez de rebaixar o Vite.
- **Cotação vencida:** aceitei a recomendação de bloquear USD depois de 24h sem cotação nova, depois de
  ver a alternativa (fallback para a última cotação conhecida) e o custo de cada uma.

---

## 2. Onde a IA errou e como foi detectado

Casos reais deste repositório, em ordem de gravidade.

### 2.1 Idempotência quebrada pelo timestamp no hash
O código inicial da liquidação aceitava `settledAt` vindo do cliente e o incluía no hash da
requisição; sem ele, usava `Instant.now()`. Cada retry tinha um hash diferente, então **o mesmo pedido
reenviado nunca era reconhecido como repetição**, justamente o cenário que a idempotência deve cobrir.
- **Como detectei:** revisão do código no diagnóstico inicial, antes de existir teste para retry.
- **Correção:** `84fc0d1`: data da liquidação vem do relógio do servidor (`Clock` injetado) e o hash
  cobre só o que o cliente envia (receivable + moeda), com testes do use case.

### 2.2 Teste com dublê que mentia sobre a regra de negócio
Um teste antigo da liquidação usava um `PricingEngine` falso que devolvia spread de **2,0%** para cheque
pré-datado; o valor real é **2,5%**. O teste passava, mas provava uma regra que não existe.
- **Como detectei:** ao reescrever a liquidação com auditoria, comparando o dublê com as strategies reais.
- **Correção:** os dublês foram substituídos por testes de integração com PostgreSQL real, que verificam
  `spread_rate = 0.025000` gravado no banco.

### 2.3 Valores esperados "chutados" nos testes
Duas vezes a IA escreveu o valor esperado de um teste de câmbio sem calcular:
- escreveu `16568.17` para 90000.00 / 5.4321; o correto é `16568.18` (16568.178…, HALF_EVEN);
- escreveu `16218.17` para um caso em USD; o correto é `15874.10`.
- **Como detectei:** recalculando o valor de forma independente (Node num caso, um programa Java com
  `BigDecimal` no outro) antes de aceitar o teste. Um esperado errado ou faz o teste falhar sem motivo
  ou, pior, é "corrigido" ajustando o código até bater.
- **Regra que ficou:** valor esperado em teste financeiro é calculado fora do código testado, ou vem dos
  golden cases.

### 2.4 Falso verde num teste de mutação
Para provar que um teste protege o escape de `%` e `_` no filtro de cedente, a IA removeu o escape com
`sed` e rodou os testes: todos passaram. Parecia que o teste não protegia nada, mas **a mutação nunca
tinha sido aplicada**: o padrão do `sed` não casou com o arquivo.
- **Como detectei:** o `grep` de conferência da mutação voltou vazio. Refeita com um padrão simples, o
  teste falhou como deveria.
- **Regra que ficou:** toda mutação é conferida (grep do trecho alterado) antes de interpretar o resultado.

### 2.5 Isolamento entre classes de teste
Um teste de API gravou uma cotação "12h atrás". Como o banco do Testcontainers é compartilhado entre
classes, essa cotação passou a ser a "mais recente" para **outra** classe de teste, que recebeu o id de
uma cotação que não era a sua.
- **Como detectei:** falha em outra classe, aparentemente sem relação com a mudança.
- **Correção:** cada classe grava as suas cotações em datas bem separadas (-30, -60 e -90 dias), com
  comentário explicando a dependência.

### 2.6 Suposições sobre formato não verificadas
- O teste de log assumia o campo `"log.level"` no JSON; o Spring Boot 4 grava `"log":{"level":...}`.
  Detectado pelo teste falhando contra a saída real.
- O README dizia que o health responde `{"status":"UP"}`; a resposta real inclui `groups`. Detectado
  rodando cada comando do README contra a aplicação antes do commit.
- No painel, a IA rotulou o spread como "taxa mensal (base + spread)"; o campo é **só o spread**.
  Detectado conferindo o contrato no backend antes de publicar a tela.

---

## 3. O que não deleguei

- **Premissas de negócio.** A IA levanta as opções e os custos; a escolha (prazo, escopo, o que cortar)
  é minha e está registrada no SPEC e no DECISIONS.
- **Aprovar commits, push e merge.** Nenhum commit foi feito sem minha aprovação explícita. Li o diff de
  cada PR antes de mergear, e os merges foram feitos por mim.
- **Abrir os PRs.** Abri cada um no GitHub; a IA preparava a descrição.

---

## 4. Como valido o que a IA entrega

| Mecanismo | O que pega |
|---|---|
| Golden cases C1–C3 ao centavo | Erro de fórmula, de ordem de arredondamento ou de conversão |
| Testes de integração com PostgreSQL real (Testcontainers) | Constraint, trigger, SQL nativo e concorrência que um dublê esconde |
| Mutação manual nos pontos críticos | Teste que passa sem proteger nada |
| Verificação manual no navegador contra o backend real | Duplo clique, queda do backend, filtros e paginação de ponta a ponta |
| Commit dividido validado isoladamente | Commit intermediário que não compila ou não passa |
| CI com lint como erro e falha se teste for pulado | Warnings ignorados e testes que não rodaram |
