## Context

`/history/summary` calcula renda por mês cheio (salário efetivo mais extras) e não aceita `types`, `q` nem `author`. A timeline já resolve visibilidade e filtros em `TimelineService.timeline`. A faixa precisa casar com a lista exibida.

## Goals / Non-Goals

**Goals**
- Totais coerentes com os filtros da lista, calculados no servidor sobre o período inteiro.
- Contrato aditivo, sem quebrar mobile nem MCP.

**Non-Goals**
- Mudar `/history/summary`, contar eventos de sistema, separar verbas de patrimônio, outros canais.

## Decisions

1. **Totais no endpoint da timeline** (escolha do usuário na exploração), não em endpoint novo nem estendendo `/history/summary`. Assim os filtros são os mesmos por construção.
2. **Gastos:** reusar `LedgerEntryRepository.sumHistory(userId, from, to, HistoryFilter(pattern, null, author))`, que já aplica visibilidade, exclusão lógica, `q` e `author`. Só roda se `EXPENSE` está em `types`.
3. **Rendas:** nova soma `IncomeEntryRepository.sumTimeline(ownerId, from, to, filterText, pattern)` (JPQL com `COALESCE(SUM(...), 0)`), exposta por `IncomeQuery.extraTotal(ownerId, from, to, pattern)`. Só roda se `INCOME` está em `types` e `author` não é `OTHERS`, igual ao feed.
4. **`balance`** é `income.subtract(expenses)` com `Money`; sem arredondamento extra.
5. **Só na primeira página:** `totals` é calculado quando `cursor == null`; com cursor a resposta traz `null`, evitando duas somas por clique em "Carregar mais". Sem cache (regra do projeto). `TimelinePageResponse` ganha `totals` anulável com `MoneyJson.Dto`.
6. **Web:** `TimelinePageDTO` ganha `totals`. `TimelineFeed` guarda `totals` do primeiro carregamento e não o sobrescreve em `loadMore`. A faixa é um componente pequeno dentro de `TimelineView`, com formatação `formatBRL` e `signedBRL` existentes; anúncio na região `aria-live` já existente.

## Risks / Trade-offs

- Mais duas consultas de soma na primeira página: aceitável, ambas indexadas por período e dono; sem cache por regra do projeto.
- Gastos em verbas de patrimônio contam como saída, diferente do `/history/summary`; documentado como decisão e não como bug.
- `mcp/src/generated/api.d.ts` fica desatualizado até regenerar; tarefa explícita.

## Canais

API e web afetados. Android, desktop e MCP não mudam de comportamento (MCP só regenera tipos).

## Migration Plan

Campo novo opcional e aditivo; sem migração de dados. Rollback é reverter o deploy.

## Open Questions

Nenhuma.
