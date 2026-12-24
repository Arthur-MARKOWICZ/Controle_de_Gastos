## 1. Backend: classe FIAGRO (TDD)

- [x] 1.1 Testes falhando: cadastro `FIAGRO` e tipo inválido; resumo com `fiagros` separado, nos totais, sem cotação e sem vazar a outro usuário
- [x] 1.2 Migração `V49` (`asset_type VARCHAR(6)` + CHECK; `fiagros_cost`/`fiagros_current` com `DEFAULT 0`), `AssetType.FIAGRO`, `PortfolioSummary`, assembler e controller do resumo
- [x] 1.3 Teste falhando e implementação: snapshot e `GET /evolution` com Fiagros, incluindo mês antigo com "0.00"
- [x] 1.4 Teste falhando e implementação: importação aceita `fiagro` (parser, instrução e exemplo do modelo, `allowableValues`)
- [x] 1.5 Teste falhando e implementação: relatório com seção de Fiagros e aviso novo (`StockPurchase` com `AssetType`)

## 2. Backend: alterar classe (TDD)

- [x] 2.1 Testes falhando da rota: move todos os lotes do ticker, não toca outro usuário, 404, 400, 401, sem log de ticker com valores
- [x] 2.2 Implementar em `StockLotService`, repositório e `StockLotController`

## 3. Contrato e decisão

- [x] 3.1 ADR-0052 em `docs/decisions/` e índice, se houver
- [x] 3.2 Atualizar `docs/api/openapi.yaml` e regenerar os tipos do MCP

## 4. Web

- [x] 4.1 Testes falhando: três grupos, cadastro de Fiagro, carteira só com Fiagro, alterar classe (sucesso e erro), rótulo do provento
- [x] 4.2 `api.ts`, `CarteiraPage`, `Evolution`, `ImportDialog` e `labels.ts`

## 5. Android

- [x] 5.1 Testes falhando em `CarteiraScreenUiTest` e no gateway para os mesmos casos
- [x] 5.2 `InvestmentsContract`, gateway, `CarteiraScreen`, `CarteiraProducts`, `CarteiraImport` e texto de `ReportsScreen`

## 6. Verificação

- [x] 6.1 Rodar as verificações do README.md (backend, web, MCP, Android)
- [x] 6.2 Conferir com a chave configurada se um ticker de Fiagro retorna cotação e anotar o resultado no ADR-0052 (adiada por decisão do usuário: sem chave de cotação no ambiente; cotação de Fiagro NÃO conferida, ver ADR-0052)
- [x] 6.3 Conferir a Carteira no navegador (claro, escuro e largura de celular)
