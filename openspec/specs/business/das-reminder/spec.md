# business/das-reminder Specification

## Purpose
Lembra o MEI do vencimento mensal do DAS e permite marcar cada competência como paga, sem calcular valor nem emitir guia.

## Requirements

### Requirement: Monthly DAS status
Para `MEI`, a API SHALL listar as competências desde a abertura, limitadas aos últimos 12 meses até o mês corrente, com vencimento no dia 20 do mês seguinte e se foram marcadas como pagas. `AUTONOMOUS` MUST receber 409.

#### Scenario: Due date
- **WHEN** o MEI consulta a competência "2027-01"
- **THEN** o vencimento informado é "2027-02-20"

#### Scenario: Before opening
- **GIVEN** abertura em "2027-03-15"
- **WHEN** consulta as competências
- **THEN** não há competência anterior a "2027-03"

### Requirement: Mark DAS as paid
O titular SHALL marcar e desmarcar uma competência como paga, de forma idempotente. Marcar MUST NOT criar gasto nem alterar saldo.

#### Scenario: Mark twice
- **WHEN** o titular marca "2027-01" como paga duas vezes
- **THEN** as duas respostas têm sucesso e existe um único registro

#### Scenario: Invalid competence
- **WHEN** marca uma competência futura ou anterior à abertura
- **THEN** a API responde 400

### Requirement: Monthly DAS reminder
Com `DAS_DUE` ligado, o sistema SHALL criar, do dia 15 ao 20 em America/Sao_Paulo, um único alerta da competência anterior não paga. O alerta e o push MUST NOT trazer valores.

#### Scenario: Unpaid
- **GIVEN** `DAS_DUE` ligado e "2027-01" não paga
- **WHEN** chega "2027-02-15"
- **THEN** um alerta é criado, e rodar de novo não cria outro

#### Scenario: Already paid
- **GIVEN** "2027-01" marcada como paga
- **WHEN** chega "2027-02-15"
- **THEN** nenhum alerta é criado
