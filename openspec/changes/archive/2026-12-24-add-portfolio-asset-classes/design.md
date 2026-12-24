## Context

`AssetType` tem `STOCK` e `FII` (coluna `stock_lot.asset_type VARCHAR(5)` com CHECK, V43). O `PortfolioSummaryAssembler` já separa `stocks` e `fiis`, e web e Android mostram as duas listas. A evolução guarda colunas por classe (V47). O relatório usa `StockPurchase(boolean fii)`. Não há edição de lote.

## Goals / Non-Goals

**Goals:** classe `FIAGRO` de ponta a ponta e correção da classe sem perder lotes.

**Non-Goals:** classificar automaticamente; novas classes; reprocessar histórico; edição de outros campos do lote.

## Decisions

- **`FIAGRO` como terceiro valor de `AssetType`**, repetindo o caminho do FII (lista `fiagros`, colunas `fiagros_cost`/`fiagros_current`, seção no relatório). `V49` alarga `asset_type` para `VARCHAR(6)`, troca o CHECK e adiciona as colunas do snapshot com `DEFAULT 0`. Alternativa descartada: trocar `stocks`/`fiis` por um mapa por classe, que quebraria o contrato.
- **Alteração por ticker**, `PUT /api/v1/investments/stocks/tickers/{ticker}/asset-type` com `{"assetType":"FII"}`: a classe é propriedade do ativo e o resumo agrega por ticker. Alternativa descartada: PATCH por lote, que exigiria repetir a ação e deixaria o ticker dividido em dois grupos.
- **Relatório:** `StockPurchase` passa de `boolean fii` para `AssetType`.
- **Proventos:** FIAGRO usa `FII_INCOME` (mesmo tratamento no líquido do app: sem imposto calculado); só o rótulo muda. Evita migração e valor de enum novo.
- **Canais:** API, web e Android mudam; MCP só regenera tipos (repassa o resumo); desktop não tem carteira; iOS fica compilando no KMP, sem declarar teste.
- **ADR-0052** (emenda o ADR-0047) registra a classe e a rota pública nova.

## Risks / Trade-offs

- App Android antigo ignora `fiagros` (a posição some da lista, mas entra nos totais) e falha ao ler `"FIAGRO"` em listagem ou prévia de importação → publicar o APK junto; hoje não há usuários externos conhecidos (suposição).
- Cotação de Fiagro pela bolsai/brapi não foi conferida (o ADR-0051 testou ação, unit, FII, ETF e BDR) → conferir com a chave antes de encerrar; sem cotação, a posição aparece "Sem cotação" e o resumo fica parcial.
- Meses passados da evolução mantêm a classe antiga após uma reclassificação → aceito.
- Rollback de código com linhas `FIAGRO` gravadas quebra a leitura do enum → reclassificar antes de voltar a versão.
