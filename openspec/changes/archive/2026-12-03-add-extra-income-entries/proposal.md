# Proposal

## Why

O módulo `income` modela só a renda mensal fixa (`MonthlyIncome`, vigente "a partir de"). 13º, férias, PLR, restituição de IR e freelas ficam fora do sistema ou obrigam a editar a renda do mês, o que a propaga para os meses seguintes e distorce o histórico (issue #89, NEG-007).

## What Changes

- Nova entidade `IncomeEntry`: renda avulsa com valor, descrição e data; a competência é o mês da data em `America/Sao_Paulo`. Vale só na sua competência, sem carry-forward.
- API para registrar, listar (por mês) e remover (remoção lógica) rendas extras; só o titular opera.
- Os extras do mês somam ao dinheiro não alocado: `summary` (`unallocated`), `historySummary` (`income` dos relatórios) e o sinal `UNALLOCATED_INCOME` do fechamento do mês.
- A regra `soma-base ≤ renda` continua comparando só com a renda fixa; o carry de `LIMIT`/`FIXED` não muda.
- Clientes web, desktop e Android ganham registrar, listar e remover.
- Migração Flyway `V26` (`income_entry`) e ADR-0038.

## Capabilities

### New Capabilities
- `income/extra-income`: renda extra avulsa por competência (registro, listagem, remoção, autorização e efeito no não alocado).
- `ui-web/extra-income`: registrar, listar e remover rendas extras na web.
- `ui-desktop/extra-income`: o mesmo no desktop.
- `ui-mobile/extra-income`: o mesmo no Android.

### Modified Capabilities
- `ledger/month-closing`: `UNALLOCATED_INCOME` passa a usar renda fixa + extras do mês fechado, e o `income` do payload inclui os extras.

## Impact

- Backend: módulo `income` (entidade, repositório, serviço, controller, `IncomeQuery`); consumo em `ledger` (`LedgerController.summary`, `LedgerService.historySummary`, `MonthClosingService`). Sem módulo novo.
- Banco: `V26__create_income_entry.sql`.
- Contrato: `docs/api/openapi.yaml` (rotas novas e `summary` inalterado em forma).
- Docs: ADR-0038; `docs/privacy/inventario-de-dados.md` lista `income_entry`.
- ADRs relacionados: 0006 (renda mensal), 0007 (ledger/saldo), 0028 (histórico), 0036 (fechamento). Nenhum é contradito: a renda fixa e o carry ficam como estão.

## Fora do escopo

- Editar uma renda extra (remover e registrar de novo).
- Recorrência de renda extra e compartilhamento com participantes.
- Novas tools do MCP (os tipos gerados acompanham o contrato, sem tool nova).
- Cache, filas ou módulo novo.
