# Spec Delta

## ADDED Requirements

### Requirement: Fully sold tickers are not queried
A rodada de cotações MUST consultar apenas tickers em que algum titular tenha quantidade líquida maior que zero.

#### Scenario: Sold out
- **GIVEN** o único titular de MGLU3 vendeu tudo
- **WHEN** a rodada executa
- **THEN** MGLU3 não é consultado
