# investments/asset-fundamentals Specification

## Purpose
Mostra os fundamentos dos ativos em carteira, obtidos do provedor de cotação, sem requisições além de uma por ticker por semana.

## Requirements

### Requirement: Weekly fundamentals refresh
Com a bolsai configurada, o sistema SHALL buscar os fundamentos de cada ticker com posição no máximo uma vez a cada 7 dias, com uma única requisição por ticker (ações: fundamentos; FIIs e Fiagros: dados de fundo), sem exceder 50 requisições por dia. Falha MUST manter o dado anterior; limite excedido MUST parar a rodada. Resposta inválida ou erro 4xx do ticker conta como a consulta dos 7 dias; falha de rede ou 5xx MUST mandar o ticker para o fim da fila, e três seguidas param a rodada.

#### Scenario: Recent data is not fetched again
- **GIVEN** os fundamentos de PETR4 têm 3 dias
- **WHEN** a rodada executa
- **THEN** PETR4 não é consultado

#### Scenario: Invalid response for one ticker
- **GIVEN** a consulta de PETR4 devolve um corpo inválido
- **WHEN** a rodada executa de novo na mesma semana
- **THEN** PETR4 não é consultado e o dado anterior permanece

#### Scenario: Failing tickers do not block the queue
- **GIVEN** três tickers falham por rede e a rodada para
- **WHEN** a rodada seguinte executa
- **THEN** os tickers ainda não consultados vêm antes deles

#### Scenario: No bolsai key
- **GIVEN** só a brapi está configurada
- **WHEN** a rodada executa
- **THEN** nenhum fundamento é consultado e a cotação segue normal

### Requirement: Titular reads indicators
`GET /api/v1/investments/indicators` SHALL trazer, por ticker do titular, a data de referência e os indicadores disponíveis: LPA, VPA, DY 12m, ROE, ROIC, margens, endividamento e EV/EBITDA para ações; VPA, DY 12m e vacância para fundos. Indicador ausente MUST ser null. Exige premium (403 `PREMIUM_REQUIRED`) e autenticação (401).

#### Scenario: Ticker without coverage
- **GIVEN** um ETF sem fundamentos no provedor
- **WHEN** o titular premium consulta
- **THEN** o ticker aparece com indicadores null

#### Scenario: Free titular
- **WHEN** um titular sem premium consulta
- **THEN** a resposta é 403 `PREMIUM_REQUIRED`

### Requirement: Multiples use the daily quote
P/L e P/VP SHALL ser calculados como cotação ÷ LPA e cotação ÷ VPA, com duas casas, e MUST ser null sem cotação ou com LPA ou VPA menor ou igual a zero.

#### Scenario: Negative earnings
- **GIVEN** LPA "-1.50" e VPA "10.00" com cotação "20.00"
- **WHEN** o titular consulta
- **THEN** P/L é null e P/VP é "2.00"
