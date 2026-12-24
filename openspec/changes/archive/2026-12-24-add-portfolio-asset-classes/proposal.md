## Why

A issue #156 pede que a carteira separe ações, fundos imobiliários (FII) e Fiagros. Hoje só há `STOCK` e `FII`: um Fiagro precisa ser cadastrado como um dos dois. Além disso, lotes anteriores ao tipo de ativo (e linhas importadas sem `tipo`) ficaram como ação, e a única correção é excluir e recadastrar.

## What Changes

- Novo tipo de ativo `FIAGRO`, no cadastro manual e na importação por planilha (`fiagro`).
- O resumo da carteira ganha a lista `fiagros` (aditivo), somada aos totais como `stocks` e `fiis`.
- Nova rota para alterar a classe de um ticker (todos os lotes do titular), sem excluir lotes.
- Web e Android: listas separadas de Ações, FIIs e Fiagros e o controle para alterar a classe.
- Evolução mensal e relatório de apoio ao imposto de renda passam a ter a classe Fiagro; o texto do aviso do relatório cita Fiagros.
- Proventos: o rótulo `FII_INCOME` passa a "Rendimento de FII/Fiagro" (valor do enum inalterado).

Fora do escopo:

- Classificação automática do ticker por fonte externa.
- Outras classes (ETF, BDR, unit): continuam como ação.
- Reescrever meses passados da evolução.
- Vendas, cálculo de imposto sobre Fiagro e novo tipo de provento.
- Desktop (não tem carteira) e iOS (sem macOS/Xcode para testar).

## Capabilities

### New Capabilities

- `investments/fiagro-positions`: Fiagros registrados como lotes da B3, apresentados à parte das ações e dos FIIs.

### Modified Capabilities

- `investments/stock-lots`: `assetType` aceita `FIAGRO`; o titular altera a classe de um ticker.
- `investments/portfolio-summary`: totais e listas incluem `fiagros`.
- `investments/stock-import`: `tipo` aceita `fiagro`.
- `investments/wealth-evolution`: nova classe Fiagros no histórico.
- `reporting/tax-support`: seção própria de Fiagros e aviso atualizado.
- `ui-web/carteira`: listar Fiagros separados e alterar a classe.
- `ui-mobile/carteira`: idem no Android.

## Impact

- Backend `investments` (tipo, resumo, lotes, importação, snapshot) e `reporting`; migração `V49`.
- API: `docs/api/openapi.yaml`, tipos gerados do MCP. O MCP repassa o resumo sem mudança de código.
- Web `CarteiraPage`, Android/KMP `CarteiraScreen` e gateway.
- ADRs: restringem ADR-0034 (módulo de investimentos), ADR-0047 (FII como `assetType`) e ADR-0051 (cotação). Um ADR-0052 novo registra a classe `FIAGRO` e a rota pública nova, emendando o ADR-0047.
- Sem dependência, cache, fila ou serviço novo.
