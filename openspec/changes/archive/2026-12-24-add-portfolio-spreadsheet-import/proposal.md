# Proposal

## Why

Cadastrar a carteira lote a lote em `/carteira` cansa quando há dezenas de compras, e a B3 não
oferece API de varejo. A importação por planilha-modelo enviada pelo titular resolve isso sem
conexão com a B3, Open Finance ou scraping (issue #154).

## What Changes

- Planilha-modelo xlsx gerada pelo backend: `ticker`, `quantidade`, `preco_unitario`,
  `data_compra`, `tipo` (opcional: `acao` padrão ou `fii`) e `exemplo`.
- Pré-visualização sem gravar (válidos, rejeitados com motivo, duplicados) e confirmação que cria
  os lotes. Duplicado vem desmarcado e pode ser marcado.
- Web e Android: botão **Importar** no hub e no estado vazio da Carteira, com passo a passo,
  download do modelo, envio do arquivo, prévia e confirmação.
- ADR-0049 novo (contrato público) emendando o ADR-0034; atualizar o intent
  `rastreamento-investimentos` e o inventário de `docs/privacy`.

## Fora de escopo

- API da B3, Open Finance, Pluggy/Belvo, senha da B3 ou raspagem de `investidor.b3.com.br`.
- Ler o Excel/PDF nativo da B3.
- CDB, LCI/LCA, Tesouro, poupança, proventos, vendas e IR.
- MCP e desktop.
- Recomendação de ativo ou alocação.

## Capabilities

### New Capabilities
- `investments/stock-import`: modelo, pré-visualização e confirmação da importação de lotes.

### Modified Capabilities
- `ui-web/carteira`: fluxo de importação no hub (requisitos adicionados).
- `ui-mobile/carteira`: mesmo fluxo no Android (requisitos adicionados).

## Impact

- Backend `investments`: três endpoints sob `/api/v1/investments/stocks/import`; usa o Apache POI
  já presente. Sem migração, sem dependência nova, sem cache. OpenAPI e clientes regenerados.
- Web (`CarteiraPage`, `lib/api.ts`) e Android (`CarteiraScreen`, `InvestmentsContract`,
  `AndroidApiGateway`).
- ADRs que restringem: 0006 (dinheiro), 0034/0047 (módulo de investimentos), 0044 (arquivo em
  memória e limites de multipart). Exportação e exclusão de conta já cobrem os lotes.
