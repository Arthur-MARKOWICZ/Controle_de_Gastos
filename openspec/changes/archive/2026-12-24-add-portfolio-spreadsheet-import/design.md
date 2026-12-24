# Design

## Context

Lotes são criados um a um por `StockLotService.register` (`investments`). A importação de extrato
(ADR-0044) já resolveu upload em memória: multipart global de 512 KB / 600 KB sem arquivo
temporário e `client_body_buffer_size 1m` em todo `/api/` no nginx. Apache POI (`poi-ooxml`) já é
dependência. Depois da issue, o lote ganhou `assetType` STOCK/FII (ADR-0047).

## Goals / Non-Goals

**Goals:** regras de validação únicas (as do domínio), nada persistido antes da confirmação,
reenvio seguro.

**Non-Goals:** ver proposal.md (Fora de escopo). Sem sessão de importação no servidor.

## Decisions

- **Contrato** (sob `/api/v1/investments/stocks/import`): `GET /template`; `POST /preview`
  (multipart `file`) → `{lines:[{row,status,reason,ticker,quantity,unitPrice,purchaseDate,assetType}]}`;
  `POST /` `{lines:[{ticker,quantity,unitPrice,purchaseDate,assetType,acceptDuplicate,matchOnly}]}` →
  `{created,skipped}`. Mesmo formato de duas chamadas do ADR-0044; dinheiro no formato `MoneyJson`
  já usado pelos lotes. Máximo de 500 linhas também na confirmação.
- **Modelo gerado com POI**, não arquivo binário versionado: cabeçalhos e parser ficam na mesma
  classe e não divergem.
- **Leitura com POI** (só a primeira aba, colunas pelo nome do cabeçalho). Antes de abrir,
  somar o tamanho descompactado das entradas do zip e recusar acima de 5 MB: 512 KB comprimidos
  podem virar um DOM grande demais, e o limite padrão do POI é por razão, não absoluto.
- **Dinheiro:** célula numérica vira `BigDecimal.valueOf(double)` (representação mais curta, a que
  o usuário digitou) e é recusada se tiver mais de duas casas. O `double` é só o formato de
  armazenamento do Excel; nenhum cálculo usa `double`.
- **Validação:** a mesma `B3Ticker.of` e `StockLot.register`; o motivo da rejeição é a mensagem da
  exceção. Alternativa de duplicar regras no parser foi rejeitada.
- **Duplicados por contagem** de (ticker, quantidade, preço, data) contra os lotes do titular,
  numa única consulta. `assetType` fica fora da chave, como na issue. Sem coluna de impressão
  digital: compras idênticas são legítimas, então não há índice único possível.
- **`matchOnly` na confirmação:** sem a duplicada desmarcada no pedido, a linha nova igual a ela
  casaria com o lote existente e seria ignorada. O cliente envia as desmarcadas com `matchOnly`:
  consomem o lote como as aceitas, nunca são criadas (mesmo se o lote sumiu depois da prévia) e
  não contam em `skipped`.
- **Concorrência:** a confirmação pega `pg_advisory_xact_lock` por titular (padrão já usado em
  `identity`) antes de contar duplicados, para o clique duplo não gravar duas vezes.
- **Android:** `ActivityResultContracts.OpenDocument` para escolher, `FileProvider` existente
  (`openReport`) para entregar o modelo. Lógica da prévia no código comum (KMP); só o seletor é
  Android.

## Risks / Trade-offs

- [Lote criado por outra via entre prévia e confirmação] → é ignorado e contado em `skipped`.
- [Duplicado aceito + reenvio da mesma confirmação grava de novo] → aceite é explícito; o botão
  fica desabilitado durante o envio e o lote pode ser excluído.
- [Lote manual não usa o lock] → corrida só entre ação manual e importação do próprio titular.
- [Ticker de FII marcado como ação] → a API não verifica o tipo na B3, como no cadastro manual.

## Migration Plan

Sem migração de banco. Rollback: reverter a versão; os lotes importados são lotes comuns.
