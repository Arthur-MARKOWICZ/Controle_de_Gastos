# Proposal

## Why

A issue #122 (sub-issue da #115) completa o feed da linha do tempo com os fatos que hoje só aparecem em telas separadas ou abrindo as revisões de cada gasto: fechamento de mês, recorrência confirmada, edição e exclusão. Sem isso a linha do tempo não responde "o que aconteceu na conta". Esta change é só backend e estende o `GET /api/v1/timeline` da change `add-timeline-endpoint` (#121), da qual depende.

## What Changes

- Quatro novos `TimelineType`: `MONTH_CLOSING`, `RECURRING_CONFIRMED`, `EXPENSE_EDITED`, `EXPENSE_DELETED`. O filtro `types` passa a aceitá-los, combinados com `EXPENSE` e `INCOME`.
- `MONTH_CLOSING`: vem de `month_closing_ack` (momento em que o titular marcou o fechamento como visto).
- `RECURRING_CONFIRMED`: vem de `recurring_occurrence` com status `CONFIRMED`, usando o `resolvedAt` e o valor do gasto gerado.
- `EXPENSE_EDITED` e `EXPENSE_DELETED`: vêm de `ledger_entry_revision` (`EDIT`/`DELETE`). A edição traz o texto resumido "antes → depois" (valor e descrição); a exclusão traz o valor e a descrição que o gasto tinha.
- Eventos de sistema entram no feed no horário em que ocorreram: `occurredAt` é o dia em America/Sao_Paulo e `createdAt` o instante exato.
- Itens do feed ganham `summary` (texto pt-BR, só em eventos de edição) e `entryId` (gasto de origem, em edição/exclusão/recorrência), para os clientes abrirem a tela de origem. `amount` é omitido em `MONTH_CLOSING` (sem valor) e `description` pode ser `null`.
- OpenAPI regenerado do código (ADR-0037).

## Capabilities

### New Capabilities
Nenhuma.

### Modified Capabilities
- `ledger/timeline`: o filtro `types` passa a aceitar os seis tipos (requisito `Timeline filters` modificado); o delta também ganha os tipos de evento de sistema e auditoria, a regra de data/hora desses eventos e a autorização deles (requisitos novos).

## Impact

- Backend: `ledger` (leitura keyset em `LedgerEntryRevisionRepository`, `MonthClosingAckRepository`, `RecurringOccurrenceRepository`; `TimelineService` passa a juntar mais fontes). Sem módulo novo, sem migração, sem cache. Índice de `ledger_entry_revision (owner_id, changed_at desc, id desc)` já existe (V15).
- ADRs: ADR-0027 (trilha de edições), ADR-0031 (recorrências), ADR-0036 (fechamento), ADR-0037 (OpenAPI), ADR-0001 e ADR-0006. Nenhum precisa de atualização.
- Dependência: `add-timeline-endpoint` (#121) implementada primeiro; esta change reutiliza seu cursor, comparador e filtros.
- Fora do escopo: UI web/Android/desktop/MCP; anotações livres no feed; participantes verem edição/exclusão (segue a regra atual de revisões: só o titular da verba); desfazer exclusão; tabela `timeline_event` (débito consciente da #115); alterar `/history` ou os endpoints de revisão.
