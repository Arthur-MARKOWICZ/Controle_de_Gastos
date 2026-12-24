# portfolio-summary Specification

## Purpose

Permite que o titular consulte o resumo da carteira de investimentos com
totais, agregação por ativo da B3, preço médio, detalhe de CDBs e P&L simples
desde a compra, sem misturar com o orçamento de verbas.

## Requirements

### Requirement: Titular reads portfolio summary
A API SHALL expor `GET /api/v1/investments/summary` para o titular autenticado.
A resposta 200 MUST trazer `complete`, totais monetários, `stocks` agregados
por ticker e `cdbs` por posição. Sem posições, MUST responder 200 com totais
zero, listas vazias e `complete` true.

#### Scenario: Empty portfolio
- **WHEN** o titular sem lotes nem CDBs consulta o resumo
- **THEN** a API responde 200 com `complete` true, totais "0.00", `stocks` [] e `cdbs` []

#### Scenario: Summary does not touch the budget
- **GIVEN** um titular com verbas, lotes e CDBs
- **WHEN** ele consulta o resumo
- **THEN** nenhum lançamento é criado e nenhum saldo de verba muda

### Requirement: Stocks are aggregated by ticker with average price
Cada item de `stocks` MUST agrupar os lotes do mesmo ticker: quantidade total,
`averagePrice` = soma dos custos / quantidade total arredondada a duas casas
com HALF_EVEN, `acquisitionCost`, e a lista de lotes. Tickers MUST aparecer
mesmo sem cotação.

#### Scenario: Two lots of the same ticker
- **GIVEN** o titular tem PETR4 com 100 a "38.47" e 50 a "40.00", com cotação "41.20"
- **WHEN** ele consulta o resumo
- **THEN** `stocks` tem um item PETR4 com quantity 150, averagePrice "38.98", acquisitionCost "5847.00", currentValue "6180.00" e pnl "333.00"

#### Scenario: Average price uses HALF_EVEN
- **GIVEN** lotes cujo quociente exato não cabe em duas casas
- **WHEN** o titular consulta o resumo
- **THEN** o `averagePrice` é o quociente arredondado a duas casas com HALF_EVEN

#### Scenario: Distinct tickers stay separate
- **GIVEN** o titular tem lotes de PETR4 e VALE3
- **WHEN** ele consulta o resumo
- **THEN** `stocks` tem um item por ticker

### Requirement: Stock lot detail is included under each ticker
Cada lote em `stocks[].lots` MUST trazer id, quantity, unitPrice,
acquisitionCost, purchaseDate e, quando houver cotação do ticker,
currentValue e pnl do lote. Sem cotação, currentValue e pnl do lote MUST ser
null.

#### Scenario: Lot pnl when quoted
- **GIVEN** um lote PETR4 de 100 a "38.47" e cotação "41.20"
- **WHEN** o titular consulta o resumo
- **THEN** o lote traz currentValue "4120.00" e pnl "273.00"

#### Scenario: Lot without quote has null current fields
- **GIVEN** um lote cujo ticker ainda não tem cotação
- **WHEN** o titular consulta o resumo
- **THEN** o lote traz currentValue e pnl null, e o ticker permanece em `stocks`

### Requirement: CDB positions contribute estimated value and pnl
Cada item de `cdbs` MUST trazer id, principal, `indexer`, `cdiPercent` (nulo no
prefixado), estimatedValue e pnl = estimatedValue − principal. O estimado MUST
seguir a mesma regra da listagem de CDBs para o indexador da posição. Todo CDB
MUST entrar nos totais.

#### Scenario: CDB pnl is estimate minus principal
- **GIVEN** a data atual 2026-11-26 e um CDB com principal "10000.00", taxa "0.1250", início 2025-11-26 e vencimento 2027-11-26
- **WHEN** o titular consulta o resumo
- **THEN** o item traz `indexer` "PREFIXED", `cdiPercent` nulo, estimatedValue "11250.00" e pnl "1250.00"

#### Scenario: CDI CDB contributes its CDI estimate
- **GIVEN** a data atual 2026-11-26 e um CDB CDI com principal "10000.00", `cdiPercent` "110.00", início 2026-09-17 e vencimento 2027-09-17
- **WHEN** o titular consulta o resumo
- **THEN** o item traz `indexer` "CDI", `cdiPercent` "110.00", estimatedValue "10265.98" e pnl "265.98"
- **AND** `totalCurrent` e `totalPnl` incluem esses valores

### Requirement: Totals include only positions with current value
`totalCost`, `totalCurrent` e `totalPnl` MUST somar as ações, os FIIs e os Fiagros cotados, todos os CDBs, LCIs, LCAs e depósitos de poupança, e os títulos do Tesouro com preço. Posições sem cotação ou preço MUST NOT entrar nesses totais. `complete` MUST ser false se alguma posição do titular estiver sem cotação ou preço; caso contrário true.

#### Scenario: Incomplete summary excludes unquoted ticker from totals
- **GIVEN** PETR4 cotada (custo "3847.00", atual "4120.00") e VALE3 sem cotação (custo "2000.00"), sem outras posições
- **WHEN** o titular consulta o resumo
- **THEN** complete é false, totalCost "3847.00", totalCurrent "4120.00", totalPnl "273.00", e VALE3 aparece em stocks com currentValue e pnl null

#### Scenario: Complete summary with stocks and cdbs
- **GIVEN** só tickers cotados e um CDB com pnl "1250.00"
- **WHEN** o titular consulta o resumo
- **THEN** complete é true e os totais somam custo, valor atual e pnl das ações cotadas mais o CDB

#### Scenario: Quoted Fiagro enters the totals
- **GIVEN** só um Fiagro cotado com custo "1000.00" e valor atual "1100.00"
- **WHEN** o titular consulta o resumo
- **THEN** totalCost "1000.00", totalCurrent "1100.00" e totalPnl "100.00"

### Requirement: Portfolio summary is visible only to its titular
O resumo MUST refletir somente as posições do titular autenticado. Não há
participantes nem compartilhamento. Chamadas sem autenticação MUST receber
401. Logs MUST NOT registrar tickers com valores, totais ou P&L.

#### Scenario: Unauthenticated request
- **WHEN** um cliente sem autenticação chama o resumo
- **THEN** a API responde 401

#### Scenario: Another user does not see the titular's positions
- **GIVEN** o titular A tem lotes e CDBs
- **WHEN** o titular B consulta o resumo
- **THEN** a resposta 200 não inclui as posições de A

### Requirement: Summary covers every product and net totals
O resumo SHALL trazer também `fiis`, `fiagros`, `treasuries`, `savings`, o total de proventos recebidos e, com acesso premium, `totalNet` (bruto menos IOF e IR da renda fixa e do Tesouro). Os itens de `cdbs` MUST trazer `product`. Proventos MUST NOT entrar no P&L das posições. Sem acesso premium os campos líquidos são nulos.

#### Scenario: Mixed portfolio
- **GIVEN** um CDB, uma LCA, um depósito, um título, um FII e um Fiagro cotados
- **WHEN** o titular consulta
- **THEN** cada um aparece na sua lista e `totalCurrent` soma todos

#### Scenario: Third party sees nothing
- **WHEN** outro usuário consulta
- **THEN** recebe o próprio resumo, sem nada do titular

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
