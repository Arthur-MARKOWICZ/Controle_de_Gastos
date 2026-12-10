# Proposal

## Why

A linha do tempo da web lista eventos, mas não diz quanto entrou, quanto saiu e qual o saldo do período filtrado. O `/history/summary` não serve: não conhece `types`, `q` nem `author`, e conta a renda do mês inteiro de cada mês tocado pelo período, então os números não bateriam com a lista. Issue #126, sub-issue da #115.

## What Changes

- `GET /api/v1/timeline` passa a devolver `totals` com `income`, `expenses` e `balance` (objetos de dinheiro `{amount, currency}`, com `amount` em string decimal de duas casas) do período inteiro, com os mesmos filtros `from`, `to`, `types`, `q` e `author` da lista.
- `totals` só vem na primeira página (sem `cursor`); nas seguintes é `null`. O cliente guarda o valor da primeira.
- Só `EXPENSE` e `INCOME` entram nos totais. Eventos de sistema não têm valor somável e ficam de fora.
- `balance` é `income - expenses`, sem tratar verbas de patrimônio à parte, para bater com a soma da lista.
- Faixa "Entradas / Saídas / Saldo" no topo da visão Linha do tempo da web, que reage aos filtros e anuncia mudanças com `aria-live`.
- `/history/summary` e o contrato do mobile não mudam.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `ledger/timeline`: novo requisito de totais do período filtrado na resposta.
- `ui-web/history-timeline`: novo requisito da faixa de resumo.

## Impact

- Backend: `TimelineService`, `TimelineController` (`TimelinePageResponse`), `IncomeQuery` e `IncomeEntryRepository` (soma de rendas extras no período), reuso de `LedgerEntryRepository.sumHistory`.
- Web: `web/src/lib/api.ts` (`TimelinePageDTO`), `TimelineView.tsx`, CSS e testes.
- Contrato: campo opcional novo, aditivo. `mcp/src/generated/api.d.ts` precisa ser regenerado (`quality/api-contract`). Android não é afetado.
- Sem ADR novo, sem cache, sem dependência nova. Sem conflito com ADR existente.

## Fora do escopo

- Resumo na Lista, no mobile, no desktop ou no MCP.
- Mudar `/history/summary`.
- Contar eventos de sistema ou separar verbas de patrimônio nos totais.
- Itens expansíveis com ações (sub-issue 7).
