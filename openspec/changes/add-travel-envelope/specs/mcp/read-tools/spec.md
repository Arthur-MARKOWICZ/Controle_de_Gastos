# Spec Delta

## ADDED Requirements

### Requirement: Read tools inform currency
As consultas SHALL devolver a moeda junto de cada valor de verba, lançamento e acerto, e os subtotais por moeda recebidos da API. O MCP MUST NOT somar nem converter moedas.

#### Scenario: Consulta com viagem em euro
- **GIVEN** gastos de "1000.00" em BRL e "200.00" em EUR no período
- **WHEN** o assistente consulta os gastos
- **THEN** recebe o total "1000.00" em BRL e o subtotal "200.00" em EUR, separados

#### Scenario: Participante dependente
- **WHEN** um dependente consulta a viagem
- **THEN** recebe exatamente o que a API devolve a ele, sem planejado nem total
