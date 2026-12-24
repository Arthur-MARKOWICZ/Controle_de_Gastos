## Why

A brapi gratuita cobre só 45 tickers (ADR-0047). A bolsai gratuita cobre mais.

## What Changes

- Cotação pela bolsai quando há chave; brapi como reserva (ADR-0051).
- Rodada às 06h de terça a sábado, com o fechamento do pregão anterior.
- Limite padrão de tickers conforme o provedor.

## Impact

`investments` (adaptadores e rodada), variáveis de deploy e inventário de dados. Sem mudança
no contrato da API. Depende de `update-stock-quotes-once-daily-at-close`, ainda não arquivada.
