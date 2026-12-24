## MODIFIED Requirements

### Requirement: Default quote budget fits the free plan
O limite padrão de tickers distintos por rodada SHALL seguir o provedor em uso (150 na bolsai,
45 na brapi) e ser configurável. Ações e FIIs contam juntos.

#### Scenario: Default limit
- **GIVEN** mais tickers distintos que o limite do provedor
- **WHEN** a rodada executa
- **THEN** só a quantidade do limite é consultada e o log avisa o excesso só com contagens

## ADDED Requirements

### Requirement: Quote provider follows the configured credential
O sistema SHALL usar a bolsai quando houver chave dela e a brapi quando não houver. A
credencial MUST ir só em header.

#### Scenario: bolsai key configured
- **GIVEN** a chave da bolsai está configurada
- **WHEN** a rodada executa
- **THEN** só a bolsai é consultada

#### Scenario: Only the brapi token configured
- **GIVEN** não há chave da bolsai e há token da brapi
- **WHEN** a rodada executa
- **THEN** a brapi é consultada

### Requirement: Quotes are refreshed the morning after the session
A rodada SHALL executar uma vez, às 06h de terça a sábado em America/Sao_Paulo. Na bolsai, o
instante da cotação MUST ser a data do pregão às 18h.

#### Scenario: Friday close arrives on Saturday
- **GIVEN** um lote de "PETR4"
- **WHEN** a rodada de sábado executa
- **THEN** a cotação gravada tem o instante de sexta-feira às 18h
