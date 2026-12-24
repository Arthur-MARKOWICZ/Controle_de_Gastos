# Spec Delta

## ADDED Requirements

### Requirement: Income over the last twelve months
`GET /api/v1/investments/incomes/summary` SHALL trazer, dos proventos brutos pagos nos 12 meses até hoje, o total geral, por ticker e por mês. Só o titular acessa (sem autenticação 401) e o acesso é gratuito.

#### Scenario: Old income is out
- **GIVEN** proventos de "10.00" há 2 meses e "50.00" há 13 meses
- **WHEN** o titular consulta
- **THEN** o total é "10.00"

### Requirement: Yield received by the titular
Cada ticker do resumo de proventos SHALL trazer `yieldOnCost` (proventos 12m ÷ custo da posição) e `yieldOnValue` (÷ valor atual), em percentual, sem contar amortizações. Custo zero ou valor ausente MUST dar null. O contrato MUST descrevê-los como proventos recebidos pelo titular, não DY de mercado.

#### Scenario: Zero cost
- **GIVEN** um ticker totalmente vendido com provento recente
- **WHEN** o titular consulta
- **THEN** os dois yields são null

### Requirement: Twelve month estimate
A resposta SHALL trazer a estimativa dos próximos 12 meses, igual à média mensal dos últimos 12 vezes 12, sem amortizações, sempre com `estimate` verdadeiro.

#### Scenario: Estimate flagged
- **GIVEN** "120.00" recebidos nos últimos 12 meses
- **WHEN** o titular consulta
- **THEN** a estimativa é "120.00" marcada como estimativa
