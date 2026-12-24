# Spec Delta

## ADDED Requirements

### Requirement: Positions are net of sales
`stocks`, `fiis` e `fiagros` SHALL mostrar a quantidade comprada menos a vendida, com `acquisitionCost` = quantidade × preço médio; posição zerada MUST NOT aparecer. Em ticker com venda, `lots` mantém as compras originais com `currentValue` e `pnl` nulos, também na listagem de lotes. Totais e snapshots usam a posição líquida.

#### Scenario: Partial sale
- **GIVEN** 100 PETR4 a "30.00", venda de 40 e cotação "35.00"
- **WHEN** o titular consulta o resumo
- **THEN** quantity 60, `acquisitionCost` "1800.00", `currentValue` "2100.00" e o lote com `pnl` null

### Requirement: Allocation by asset
Cada item de `stocks`, `fiis` e `fiagros` SHALL trazer `allocationPct`, seu valor atual sobre `totalCurrent`, com duas casas; sem cotação ou com total zero, null.

#### Scenario: Half of the portfolio
- **GIVEN** PETR4 vale "500.00" e `totalCurrent` é "1000.00"
- **WHEN** o titular consulta
- **THEN** `allocationPct` de PETR4 é "50.00"
