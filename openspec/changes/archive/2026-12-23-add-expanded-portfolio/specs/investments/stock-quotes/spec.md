## ADDED Requirements

### Requirement: Default quote budget fits the free plan
O limite padrão de tickers distintos por rodada SHALL ser 45, configurável. Ações e FIIs contam juntos.

#### Scenario: Default limit
- **GIVEN** 46 tickers distintos e configuração padrão
- **WHEN** a rodada executa
- **THEN** 45 são consultados e o log avisa o excesso só com contagens
