# Proposal

## Why

Hoje o `StockQuoteRefresher` consulta a brapi.dev a cada 30 minutos no pregão (16 rodadas por dia útil) e mais uma vez por hora para tickers sem cotação. Cada ticker consome cerca de 352 requisições por mês, e o plano gratuito (15.000 por mês, 1 ticker por requisição) comporta só 42 tickers. Como os tickers são agregados entre todos os usuários, a cota estoura quando a base crescer, e o `max-tickers` apenas avisa no log. Uma única consulta por ticker após o fechamento custa cerca de 22 requisições por mês e comporta mais de 600 tickers.

## What Changes

- Substituir a rodada do pregão por **uma rodada por dia útil, após o fechamento**, às 18h30 em America/Sao_Paulo (inclui o after-market), com cron configurável.
- **Remover** a rodada horária de tickers sem cotação: o fechamento diário cobre tickers novos, e ela repetia para sempre os tickers que dão 404. Ticker cadastrado fora do horário fica "Sem cotação" até o próximo fechamento (decisão assumida, ver design).
- Fazer `max-tickers` **cortar** a lista da rodada (os primeiros N em ordem alfabética), em vez de só avisar.
- **BREAKING (config)**: a propriedade `app.investments.quotes.trading-cron` é renomeada para `close-cron` e `missing-cron` deixa de existir.
- API: o resumo da carteira passa a expor `quotedAt` (nulo sem cotação) em cada posição de ação.
- Web e Android: aviso de que a cotação é atualizada só ao final do pregão e a data da cotação junto do valor atual.
- Atualizar o ADR-0035 (cadência e orçamento).

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `investments/stock-quotes`: troca a cadência por uma rodada diária no fechamento, remove a rodada de faltantes e passa a limitar a rodada por `max-tickers`.
- `investments/portfolio-summary`: posição de ação expõe `quotedAt`.
- `ui-web/carteira`: aviso de atualização no fechamento e data da cotação.
- `ui-mobile`: mesmo aviso e data na tela Carteira (Android).

## Impact

- Backend: `StockQuoteRefresher`, `application.yml` (principal e de teste), `PortfolioStockPosition`, `StockPositionAggregator`, `PortfolioSummaryController`; testes `QuoteScheduleTest`, `StockQuoteRefresherTest`, `StockQuoteRefreshIntegrationTest` e de resumo.
- Web: `web/src/lib/api.ts`, `CarteiraPage`.
- Mobile: `InvestmentsContract.kt`, `AndroidApiGateway`, `CarteiraScreen.kt`.
- Docs: ADR-0035. Sem migração de banco e sem cache novo.
- ADRs: [ADR-0035](../../../docs/decisions/0035-provedor-de-cotacao-de-acoes.md) é atualizado neste change; [ADR-0034](../../../docs/decisions/0034-modulo-de-investimentos.md) segue válido (a cotação continua vindo da porta `QuoteProvider` e do banco).

## Out of Scope

- Calendário de feriados da B3 (feriado em dia útil gasta 1 requisição por ticker, desprezível).
- Troca de provedor de cotações.
- Desktop e MCP (não exibem a cotação da carteira) e iOS (preservado no KMP, sem validação).
- Estado persistente de "ticker não encontrado" e qualquer cache.
