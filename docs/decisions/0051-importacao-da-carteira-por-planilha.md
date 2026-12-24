# ADR-0051: Importação da carteira por planilha

## Status

Aceito. Emenda o [ADR-0034](0034-modulo-de-investimentos.md).

## Data

2026-12-23

## Contexto

A issue #154: cadastrar dezenas de compras lote a lote é cansativo e a B3 não tem API de varejo.
O ADR-0034 previa só cadastro à mão. O contrato de importação é público (web e Android).

## Decisão

- Sob `/api/v1/investments/stocks/import`: `GET /template` (xlsx gerado com POI),
  `POST /preview` (multipart `file`; situações `NEW`, `DUPLICATE`, `REJECTED`; nada é gravado) e
  `POST /` (linhas escolhidas, dinheiro como string; transação única; responde `created` e
  `skipped`). Sem sessão de importação no servidor.
- Só lotes de ações e FIIs. As regras são as do cadastro manual (`B3Ticker`, `StockLot`).
- Arquivo de até 512 KB e 500 linhas, recusado se passar de 5 MB descompactado, lido só em
  memória e **não retido**. Nome do arquivo, ticker, quantidade e valores não vão para log.
- Duplicado é contado por (ticker, quantidade, preço, data) contra os lotes do titular; só é
  criado com aceite explícito. A confirmação serializa por titular com `pg_advisory_xact_lock`.
- Sem API da B3, Open Finance, senha de terceiro ou raspagem.

## Alternativas consideradas

- **Ler o Excel/PDF nativo da B3.** Rejeitada: formato de terceiro, sem contrato.
- **Índice único por impressão digital** (como no ADR-0044). Rejeitada: compras idênticas são
  legítimas.
- **Modelo como arquivo binário versionado.** Rejeitada: cabeçalhos e parser divergiriam.

## Consequências

- Lotes importados são lotes comuns: sem migração, exportação e exclusão de conta já os cobrem.
- Duplicado aceito e reenviado grava de novo; o cliente desabilita o botão durante o envio.
- A linha nova igual a uma duplicada desmarcada exige que o cliente envie a duplicada com
  `matchOnly`, para a API casá-la com o lote existente sem poder criá-la. Web e Android fazem isso;
  um cliente novo precisa fazer o mesmo.
