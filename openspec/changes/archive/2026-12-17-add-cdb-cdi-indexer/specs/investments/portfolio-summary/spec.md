# Spec Delta

## MODIFIED Requirements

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
