## Why

A carteira só conhece CDB e ações e mostra valores brutos, então o titular não sabe quanto teria no bolso nem compara produtos. A issue #147 (plano de monetização) pede os produtos que faltam, o rendimento líquido, a comparação e a evolução patrimonial.

## What Changes

- Posições de **Tesouro Direto** (Prefixado, Selic e IPCA+ sem cupom), avaliadas pelo preço de resgate do Tesouro Transparente.
- **LCI e LCA** sobre o cadastro de CDB existente, por um campo `product`.
- **Poupança** por depósito, com crédito no aniversário pela série 195 do BCB.
- **FIIs**: o lote de B3 ganha o tipo `STOCK` ou `FII`.
- **Proventos** lançados à mão (dividendo, JCP, rendimento de FII, amortização), com líquido.
- **Líquido** de renda fixa e Tesouro: IOF e IR regressivo, e a regra de LCI/LCA pela data de emissão.
- **Comparação** entre produtos por simulação e **evolução patrimonial** mensal.
- Líquido, comparação e evolução passam pelo `PremiumAccess`; cadastrar continua livre.
- Limite padrão de tickers cotados cai de 600 para 45, para caber no plano gratuito atual da brapi.

## Capabilities

### New Capabilities
- `investments/tesouro-positions`: posições de Tesouro Direto a preço de mercado.
- `investments/lci-lca-positions`: posições de LCI e LCA.
- `investments/savings-positions`: depósitos de poupança.
- `investments/fii-positions`: FIIs na carteira.
- `investments/investment-income`: proventos lançados à mão.
- `investments/net-yield`: IOF e IR da renda fixa e do Tesouro.
- `investments/product-comparison`: simulação comparativa.
- `investments/wealth-evolution`: histórico mensal da carteira.

### Modified Capabilities
- `investments/portfolio-summary`: inclui os produtos novos, o líquido e os proventos.
- `investments/stock-lots`: tipo do ativo no lote.
- `investments/stock-quotes`: limite de tickers pelo plano gratuito.
- `ui-web/carteira`: telas dos produtos, líquido, comparação e evolução.
- `ui-mobile/carteira`: o mesmo no Android.

## Fora de escopo

- MCP e desktop.
- COTAHIST, plano pago da brapi e recálculo do passado anterior à implantação.
- Busca automática de proventos.
- Títulos com juros semestrais, RendA+ e Educa+; LCI/LCA indexada ao IPCA; CRI/CRA.
- IR sobre venda de ações e FIIs (não há registro de venda).
- Taxa de custódia do Tesouro, resgate parcial e edição de posições.
- Recomendação de investimento ou destaque de "melhor produto" (CVM).
- Cobrança e planos pagos.

## Impact

- ADRs: novo ADR-0044, que emenda o ADR-0034 (IR/IOF, produtos e histórico passam a existir), o ADR-0035 (orçamento da brapi) e o ADR-0039 (CDB passa a cobrir LCI/LCA). Sem cache, fila ou microserviço.
- Backend `investments`: migrações a partir da V35, duas fontes públicas novas (CSV do Tesouro Transparente, BCB SGS 195), rotas novas em `/api/v1/investments/`.
- Contrato OpenAPI e clientes gerados (ADR-0037); web e Android.
- Privacidade: inventário, exportação do titular e exclusão de conta.
