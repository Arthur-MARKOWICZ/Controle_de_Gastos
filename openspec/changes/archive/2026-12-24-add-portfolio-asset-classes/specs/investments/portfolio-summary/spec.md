## MODIFIED Requirements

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

### Requirement: Summary covers every product and net totals
O resumo SHALL trazer também `fiis`, `fiagros`, `treasuries`, `savings`, o total de proventos recebidos e, com acesso premium, `totalNet` (bruto menos IOF e IR da renda fixa e do Tesouro). Os itens de `cdbs` MUST trazer `product`. Proventos MUST NOT entrar no P&L das posições. Sem acesso premium os campos líquidos são nulos.

#### Scenario: Mixed portfolio
- **GIVEN** um CDB, uma LCA, um depósito, um título, um FII e um Fiagro cotados
- **WHEN** o titular consulta
- **THEN** cada um aparece na sua lista e `totalCurrent` soma todos

#### Scenario: Third party sees nothing
- **WHEN** outro usuário consulta
- **THEN** recebe o próprio resumo, sem nada do titular
