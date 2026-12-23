# investments/net-yield Specification

## Purpose
Estimativa de IOF, IR e valor líquido da renda fixa e do Tesouro.

## Requirements

### Requirement: Fixed income shows net estimate
Com acesso premium, CDB, LCI, LCA, poupança e Tesouro SHALL trazer `iof`, `incomeTax` e `netValue`, estimados para resgate hoje, além do bruto. Os dias são corridos entre a aplicação e o menor entre hoje e o vencimento. Sem acesso premium os três MUST ser nulos. Rendimento menor ou igual a zero MUST ter imposto "0.00". Poupança é isenta.

#### Scenario: Negative yield
- **WHEN** um título do Tesouro vale menos que o custo
- **THEN** `iof` e `incomeTax` são "0.00" e `netValue` é o valor atual

#### Scenario: Premium denied
- **GIVEN** um titular sem acesso premium
- **WHEN** lista posições
- **THEN** os campos líquidos vêm nulos e o bruto continua

### Requirement: Regressive income tax by holding days
O IR sobre CDB e Tesouro SHALL ser 22,5% até 180 dias, 20% de 181 a 360, 17,5% de 361 a 720 e 15% acima de 720, sobre o rendimento depois do IOF, com HALF_EVEN a duas casas.

#### Scenario: Bracket boundaries
- **GIVEN** rendimento "1000.00"
- **WHEN** os dias são 180, 181, 360, 361, 720 e 721
- **THEN** o IR é "225.00", "200.00", "200.00", "175.00", "175.00" e "150.00"

### Requirement: IOF applies below thirty days
O IOF sobre CDB e Tesouro SHALL seguir, do dia 1 ao 30: 96,93,90,86,83,80,76,73,70,66,63,60,56,53,50,46,43,40,36,33,30,26,23,20,16,13,10,6,3,0 por cento do rendimento, aplicado antes do IR.

#### Scenario: First day
- **GIVEN** rendimento "100.00" e 1 dia
- **THEN** IOF "96.00", IR "0.90" e rendimento líquido "3.10"

#### Scenario: Days 29 and 30
- **GIVEN** rendimento "100.00"
- **WHEN** os dias são 29 e 30
- **THEN** o IOF é "3.00" com IR "21.82", e "0.00" com IR "22.50"

### Requirement: LCI and LCA tax depends on the issue date
LCI e LCA com início até 2026-12-31 SHALL ser isentas; a partir de 2027-01-01 MUST pagar 5% de IR sobre o rendimento, sem IOF.

#### Scenario: Issue date boundary
- **GIVEN** rendimento "1000.00"
- **WHEN** o início é 2026-12-31 ou 2027-01-01
- **THEN** o IR é "0.00" ou "50.00"
