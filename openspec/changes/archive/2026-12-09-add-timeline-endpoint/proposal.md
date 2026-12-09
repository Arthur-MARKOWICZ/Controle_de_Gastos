# Proposal

## Why

A issue #115 propõe uma "Linha do tempo" unificada no Histórico. Hoje o histórico só mostra gastos e pagina por `page/size`, o que duplica ou perde itens quando entram dados novos entre as páginas. Esta sub-issue (#121) entrega só o backend: um feed somente leitura de gastos e rendas com paginação por cursor. Web e Android consomem em sub-issues separadas.

## What Changes

- Novo `GET /api/v1/timeline?from&to&types&q&author&cursor&size`, somente leitura, que une gastos ativos e rendas extras ativas.
- Ordem estável `(occurredAt desc, createdAt desc, id desc)`; paginação por cursor opaco (keyset), sem `page`.
- Filtros: período, tipos (`EXPENSE`, `INCOME`), texto `q` na descrição e autor (`ME`/`OTHERS`), com as mesmas regras do `history-search`.
- `TimelineService` (classe concreta, sem interface/Impl), `record TimelineEvent` e `enum TimelineType` no módulo `ledger`.
- `IncomeQuery` (interface nomeada do módulo `income`) ganha leitura das rendas extras do período para o feed.
- OpenAPI regenerado do código (ADR-0037).

## Capabilities

### New Capabilities
- `ledger/timeline`: feed unificado de gastos e rendas com cursor, filtros e autorização por dono/participante.

### Modified Capabilities

Nenhuma. `ledger/history-search` e `income/extra-income` não mudam.

## Impact

- Backend: `ledger` (service, controller, queries keyset em `LedgerEntryRepository`), `income` (`IncomeQuery` + `IncomeEntryRepository`). Sem módulo novo, sem migração, sem cache.
- ADRs: ADR-0001 (monólito modular: `ledger` já depende de `income` via `IncomeQuery`), ADR-0006/0038 (dinheiro decimal, rendas extras por competência, só do titular), ADR-0037 (contrato OpenAPI). Nenhum precisa de atualização.
- Fora do escopo: UI web/Android/desktop/MCP; fechamentos de mês, recorrências confirmadas, edições, exclusões e anotações no feed; renda mensal fixa; resumo do período (segue em `/history/summary`); tabela de eventos ou índices novos; remover ou alterar `/history`.
