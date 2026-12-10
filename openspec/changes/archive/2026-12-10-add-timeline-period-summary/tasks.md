# Tasks

## 1. Backend (TDD)

- [x] 1.1 Teste falhando e implementação de `IncomeEntryRepository.sumTimeline` e `IncomeQuery.extraTotal(ownerId, from, to, pattern)`: soma de rendas extras ativas do titular no período, com filtro de texto. Verificação: teste de repositório/serviço com renda excluída, fora do período e com `q`.
- [x] 1.2 Teste falhando e implementação em `TimelineService` de `TimelineTotals(income, expenses, balance)` na `TimelinePage`, calculado só sem `cursor`: gastos via `sumHistory`, rendas via 1.1, respeitando `types`, `q` e `author`; eventos de sistema fora. Verificação: testes dos cenários Totais do período inteiro, Totais respeitam tipo e busca, Eventos de sistema não somam, Autor OTHERS, Período vazio e Páginas seguintes.
- [x] 1.3 `TimelineController`: `TimelinePageResponse` ganha `totals` anulável com `MoneyJson.Dto`. Verificação: teste de integração da API cobrindo duas casas, saldo negativo, participante sem renda do titular, itens excluídos e `totals` nulo com `cursor`.

## 2. Contrato

- [x] 2.1 Regenerar `mcp/src/generated/api.d.ts` e conferir o teste de contrato (`quality/api-contract`). Verificação: diff só adiciona `totals`; testes de contrato verdes.

## 3. Web (TDD)

- [x] 3.1 `TimelinePageDTO` ganha `totals`; teste em `api.timeline.test.ts` do tipo/parse. Verificação: teste verde.
- [x] 3.2 `TimelineFeed` guarda `totals` da primeira página e não o troca em `loadMore`; componente da faixa com Entradas, Saídas e Saldo, sinal "−", esqueleto, sem valores em erro, anúncio `aria-live`. Verificação: testes dos cenários Faixa com totais, Saldo negativo, Filtro atualiza a faixa, Carregar mais não muda a faixa e Erro não mostra valores.
- [x] 3.3 CSS da faixa com tokens de tema claro/escuro, legível em tela estreita. Verificação: inspeção nos dois temas e em 375px.

## 4. Verificação final

- [x] 4.1 Rodar as verificações do `README.md` (backend e web: lint, tipos, testes, acessibilidade). Verificação: tudo verde.
- [x] 4.2 `openspec validate add-timeline-period-summary --strict` sem erro.
- [x] 4.3 Conferir manualmente `/gastos?view=timeline`: faixa muda com chip, busca e período, e não muda ao carregar mais. Verificação: números batem com a soma da lista.
