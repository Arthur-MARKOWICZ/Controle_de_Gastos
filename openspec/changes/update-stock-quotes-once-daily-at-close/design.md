# Design

## Context

`StockQuoteRefresher` tem duas rodadas `@Scheduled`: `refreshHeld` (`trading-cron`, 16 por dia útil) e `refreshMissing` (`missing-cron`, horária, todos os dias). Ambas passam por `run(mode)`, que serializa as rodadas com `AtomicBoolean` (a brapi aceita 1 requisição simultânea). `refresh` apenas avisa no log quando há mais tickers que `max-tickers`. A listagem lê só de `stock_quote`. O resumo da carteira (`PortfolioStockPosition`) não expõe `quotedAt`, embora `StockQuote` o tenha.

## Goals / Non-Goals

**Goals:**
- 1 requisição por ticker por dia útil, nunca em horário de pregão.
- Horário configurável e teto `max-tickers` efetivo.
- Usuário vê a idade do dado e sabe que não é em tempo real.

**Non-Goals:**
- Feriados da B3, outro provedor, estado de 404, cache.

## Decisions

1. **Uma rodada, `close-cron: "0 30 18 * * MON-FRI"`** em America/Sao_Paulo. O after-market da B3 termina às 18h; 18h30 pega o fechamento definitivo. Configurável por `app.investments.quotes.close-cron`. Renomear `trading-cron` evita um nome que mente.
2. **Remover `missing-cron` (opção a da issue).** A alternativa (b) exigiria lembrar quais tickers deram 404, ou seja, coluna e migração. A rodada do fechamento já consulta todos os tickers com lote, inclusive os sem cotação, então a única perda é a espera: lote cadastrado depois das 18h30 de sexta fica "Sem cotação" até segunda 18h30. A UI já trata esse estado. Sai também o enum `Mode` e a consulta `findMissingTickers` se ficar sem uso.
3. **`max-tickers` corta.** Depois de `findHeldTickers()`, a lista é limitada aos primeiros `maxTickers` (a consulta já devolve uma ordem estável; confirmar `ORDER BY ticker` e acrescentar se faltar) e o log segue avisando `quote_budget_exceeded tickers=<total> limit=<n>`. Cortar por ordem alfabética é determinístico e simples; o ticker cortado fica sem cotação nova, o que é preferível a estourar a cota de todos.
4. **Orçamento (ADR-0035):** 1 rodada × cerca de 22 pregões = 22 requisições por ticker por mês; a cota cobre cerca de 680 tickers. `max-tickers` padrão sobe de 30 para 600, mantendo folga de cerca de 12%.
5. **`quotedAt` no resumo.** `PortfolioStockPosition` ganha `Instant quotedAt` (nulo sem cotação), preenchido em `StockPositionAggregator` a partir de `quote.quotedAt()`, e serializado em `PortfolioSummaryController.StockResponse` como ISO 8601 UTC, igual ao já usado em `StockQuoteDTO`.
6. **UI.** Web: em `CarteiraPage`, na seção Ações, um texto de apoio "Cotações atualizadas só ao fim do pregão, não em tempo real" (elemento de texto visível, sem depender de cor) e, no cartão do ticker, "Cotado em <data>" formatado em pt-BR no fuso America/Sao_Paulo; sem cotação, mantém "Sem cotação". Android: mesmo texto e data em `CarteiraScreen`, via `PortfolioStockPositionView.quotedAt: String?`. Segue o design system e as regras de acessibilidade existentes (contraste e tamanho dos estilos `muted`/`sectionNote`).

## Risks / Trade-offs

- Cotação defasada durante o pregão: é o objetivo da issue, e o aviso deixa isso explícito.
- Falha da rodada única (429, queda do provedor) deixa o dia inteiro sem atualização; não há nova tentativa até o dia seguinte. Aceito pela simplicidade; o log registra o código de parada.
- Novo lote espera até o próximo fechamento para ganhar cotação (decisão 2).
- Contrato da API ganha um campo opcional: clientes antigos o ignoram.
- `max-tickers` em 600 depende de o plano continuar com 15.000 requisições por mês; revisar o ADR se mudar.
