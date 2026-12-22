# ADR-0042: Prazo de meta e projeção de saldo

## Status

Aceito. Complementa os ADRs [0015](0015-metas-de-acumulacao-e-organizacao-financeira.md),
[0022](0022-saldo-mensal-sem-carry-para-limite-e-compromisso.md) e [0031](0031-lancamentos-recorrentes-com-confirmacao.md).

## Data

2026-12-22

## Contexto

Metas de acumulação (`SAVINGS_TARGET`, ADR-0015) têm valor-alvo sem prazo, e o app não responde quanto
aportar por mês nem o que muda ao cortar uma verba (issue #144).

## Decisão

- **Prazo por mês:** `envelope.target_month DATE NULL` (dia 1, só em `SAVINGS_TARGET`, migration `V33`).
  `POST`/`PATCH /api/v1/envelopes` aceitam `targetMonth` `YYYY-MM`; no `PATCH`, ausente mantém e `""`
  remove. Prazo novo ou alterado é o mês corrente (America/Sao_Paulo) ou posterior.
- **`deadline` derivado** (nunca persistido) em `EnvelopeResponse` e `SummaryEnvelope`:
  `targetMonth`, `status` (`OPEN`, `REACHED`, `OVERDUE`), `monthsLeft` (inclui o mês corrente) e
  `monthlyRequired = (alvo − disponível de hoje) / monthsLeft`, arredondado para cima no centavo;
  nulo se vencida. O participante `DEPENDENT` não recebe `deadline`, porque dele derivariam saldo e alvo
  que o [ADR-0041](0041-verbas-compartilhadas-avancadas.md) oculta.
- **`POST /api/v1/projections`** (ledger), sem estado e `no-store`. POST porque os ajustes são dados
  financeiros. Corpo: `cuts[]` e `extraContributions[]` `{envelopeId, amount}`, opcionais. Resposta:
  `savedAmount`, `baseline` e `scenario`. Sem renda vigente: `409 projection.income_required`.
- **Fórmula** (só verbas ativas de que o usuário é proprietário):
  - `saída` = em `LIMIT`/`FIXED`, `max(valor-base, recorrências de despesa ativas)`; em gasto anual,
    1/12 do valor anual arredondado para cima. Metas de aporte, rendas extras e pendências não entram.
  - `sobra = renda fixa vigente − saída`; `saldo(n) = guardado nas metas + n × sobra`, `n` = 12 e 24.
  - Por meta: aporte = recorrências de aporte ativas + adicional; `reachMonth` = mês corrente +
    teto(falta / aporte) − 1. O aporte sai da sobra, não altera o saldo total e
    `freeAfterContributions = sobra − soma dos aportes`.
- Dinheiro segue o ADR-0006 (`BigDecimal`, string decimal). O contrato entra no OpenAPI gerado (ADR-0037).
- Sem cache, fila ou módulo novo; nenhum valor em log.

## Alternativas rejeitadas

"Só recorrências" (ignora o gasto sem recorrência), "média do gasto real" (volátil e difícil de explicar),
endpoint próprio para o prazo (uma chamada por card) e cenários salvos.

## Consequências

Gasto variável fora de verba não entra; verba dividida por renda (ADR-0041) entra inteira na saída do
proprietário; o que já foi lançado no mês corrente conta de novo no primeiro mês. Os clientes avisam que
é projeção, não promessa nem recomendação. Rollback: voltar clientes e backend; a coluna fica sem uso.
