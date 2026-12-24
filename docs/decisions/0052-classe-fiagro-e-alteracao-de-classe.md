# ADR-0052: Classe Fiagro e alteração de classe por ticker

## Status

Aceito. Emenda o [ADR-0047](0047-carteira-ampliada.md) e restringe o
[ADR-0034](0034-modulo-de-investimentos.md) e o [ADR-0051](0051-cotacao-pela-bolsai.md).

## Data

2026-12-24

## Contexto

A issue #156 pede ações, FIIs e Fiagros separados. Só havia `STOCK` e `FII`, e lotes antigos
ou importados sem `tipo` ficaram como ação, sem correção além de excluir e recadastrar.

## Decisão

- `FIAGRO` é o terceiro valor de `assetType`, no mesmo caminho do FII: lista `fiagros` no
  resumo (aditivo), colunas próprias no snapshot e seção própria no relatório de IR.
- Rota pública nova `PUT /api/v1/investments/stocks/tickers/{ticker}/asset-type`: a classe é
  do ativo e vale para todos os lotes do titular naquele ticker.
- Proventos de Fiagro usam `FII_INCOME`; só o rótulo muda para "Rendimento de FII/Fiagro".

## Alternativas consideradas

- Mapa por classe no lugar de `stocks`/`fiis`: quebraria o contrato.
- PATCH por lote: permitiria o mesmo ticker em dois grupos.

## Consequências e riscos

- Meses passados da evolução mantêm a classe antiga após uma reclassificação.
- App Android antigo ignora `fiagros` na lista (os totais incluem) e não lê `"FIAGRO"`.
- Rollback com linhas `FIAGRO` gravadas exige reclassificá-las antes.
- A cotação de Fiagro no provedor não foi conferida; sem cotação, aparece "Sem cotação".
