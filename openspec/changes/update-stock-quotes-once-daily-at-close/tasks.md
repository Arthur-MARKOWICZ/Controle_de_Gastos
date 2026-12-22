# Tasks

## 1. Backend: agendamento e teto (TDD)

- [x] 1.1 Reescrever `QuoteScheduleTest`: `close-cron` gera 1 execução por dia útil às 18h30 em America/Sao_Paulo, nenhuma no fim de semana e nenhuma entre 10h e 18h; remover o teste do `missing-cron`
- [x] 1.2 Em `StockQuoteRefresherTest`, escrever os testes de corte por `max-tickers` (só os N primeiros são consultados, o aviso é registrado) e de um único `fetch` por ticker na rodada
- [x] 1.3 Em `StockQuoteRefresher`: trocar `refreshHeld`/`refreshMissing` por `refreshAtClose` (`close-cron`), remover `Mode` e `missing-cron`, aplicar o corte e remover `findMissingTickers` se ficar sem uso; garantir `ORDER BY ticker` em `findHeldTickers`
- [x] 1.4 Atualizar `application.yml` principal e de teste (`close-cron`, `max-tickers: 600`) e ajustar `StockQuoteRefreshIntegrationTest`

## 2. API: `quotedAt` no resumo (TDD)

- [x] 2.1 Escrever testes do agregador e do `PortfolioSummaryApiIntegrationTest` para `quotedAt` preenchido e nulo
- [x] 2.2 Adicionar `quotedAt` a `PortfolioStockPosition`, `StockPositionAggregator` e `PortfolioSummaryController.StockResponse`

## 3. Clientes

- [x] 3.1 Web: teste em `CarteiraPage.test.tsx` do aviso e da data da cotação; implementar em `CarteiraPage` e adicionar `quotedAt` a `PortfolioStockPositionDTO`
- [x] 3.2 Android: adicionar `quotedAt` a `PortfolioStockPositionView`, ao parse em `AndroidApiGateway` (teste em `AndroidInvestmentsGatewayTest`) e exibir aviso e data em `CarteiraScreen`

## 4. Documentação

- [x] 4.1 Atualizar o ADR-0035 (cadência, remoção da rodada de faltantes, orçamento, `max-tickers`) e a menção em `docs/ideas/fundacao-tecnica.md` e `docs/privacy/inventario-de-dados.md` se citarem a cadência
- [x] 4.2 Rodar as verificações do README e `bash ~/.claude/skills/token/scripts/token.sh update .`
