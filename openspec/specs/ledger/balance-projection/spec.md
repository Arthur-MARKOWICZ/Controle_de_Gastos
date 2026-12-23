# balance-projection Specification

## Purpose

Projeção de saldo em 12 e 24 meses e simulação de cortes e aportes, sem gravar dados.

## Requirements

### Requirement: Project the balance from income, envelopes and recurrences
A API SHALL projetar, para o usuário autenticado, o saldo em 12 e 24 meses contando o mês corrente: `saldo(n) = guardado + n × sobra`, onde `guardado` é o disponível somado das metas de acumulação ativas do usuário. Valores são strings decimais com duas casas e podem ser negativos. A projeção MUST NOT gravar nada.

#### Scenario: Baseline
- **GIVEN** renda fixa "5000.00", `LIMIT` "Mercado" com base "1500.00", `FIXED` "Moradia" com base "1800.00" e recorrência "2000.00", gasto anual de "1000.00" e metas com disponível "3000.00"
- **WHEN** o usuário pede a projeção sem ajustes
- **THEN** `sobra` é "1416.66", saldo em 12 meses "19999.92" e em 24 meses "36999.84"

#### Scenario: Negative surplus
- **GIVEN** renda "1000.00", saídas "1200.00" e guardado "0.00"
- **THEN** `sobra` é "-200.00" e o saldo em 12 meses é "-2400.00"

#### Scenario: No income configured
- **GIVEN** usuário sem renda vigente
- **WHEN** pede a projeção
- **THEN** a API responde 409 sem valores

#### Scenario: Shared envelopes of others are excluded
- **GIVEN** um usuário que é participante da verba "Casa" de outra pessoa
- **WHEN** pede a própria projeção
- **THEN** "Casa" não entra na saída nem no guardado

### Requirement: Monthly surplus treats envelopes as spending ceilings
A `sobra` SHALL ser a renda fixa vigente menos a saída mensal das verbas ativas de que o usuário é proprietário: em `LIMIT` e `FIXED`, o maior entre o valor-base e a soma das recorrências de despesa ativas; em gasto anual, um doze avos do valor anual arredondado para cima no centavo. Metas de aporte, rendas extras e ocorrências pendentes MUST NOT entrar. Com orçamento do negócio `SEPARATE`, verbas `BUSINESS` MUST NOT entrar na sobra nem no guardado.

#### Scenario: Recurrence above the base
- **GIVEN** verba `FIXED` com base "1800.00" e recorrência de despesa "2000.00"
- **THEN** a saída mensal dessa verba é "2000.00"

#### Scenario: Annual expense provision
- **GIVEN** gasto anual de "1000.00"
- **THEN** a saída mensal é "83.34"

#### Scenario: Separate business envelope
- **GIVEN** modo `SEPARATE` e verba `BUSINESS` `LIMIT` com base "500.00"
- **WHEN** o titular pede a projeção
- **THEN** os "500.00" não saem da sobra

### Requirement: Simulate cutting envelopes and increasing contributions
A requisição SHALL aceitar cortes mensais em verbas `LIMIT`/`FIXED` e aportes mensais adicionais em metas de acumulação, e a resposta MUST trazer o cenário atual e o simulado lado a lado. O corte MUST ser positivo e não maior que a saída mensal da verba. O aporte adicional MUST ser positivo. Cada verba aparece no máximo uma vez por lista. Qualquer item inválido rejeita a requisição inteira.

#### Scenario: Cut increases the balance
- **GIVEN** o cenário base acima
- **WHEN** o usuário corta "200.00" de "Mercado"
- **THEN** a `sobra` simulada é "1616.66" e o saldo simulado em 12 meses é "22399.92"

#### Scenario: Cut bigger than the envelope
- **WHEN** o usuário corta "1500.01" de "Mercado" (saída "1500.00")
- **THEN** a API responde 400

#### Scenario: Wrong purpose
- **WHEN** o corte aponta uma meta, ou o aporte aponta uma verba `LIMIT`
- **THEN** a API responde 400

#### Scenario: Participant and third party
- **WHEN** um ajuste aponta verba em que o usuário é só participante
- **THEN** a API responde 403
- **WHEN** aponta verba sem relação com o usuário, inexistente ou arquivada
- **THEN** a API responde 404

### Requirement: Project each savings target
Para cada meta de acumulação ativa do usuário a resposta SHALL trazer, nos dois cenários, o aporte mensal (soma das recorrências de aporte ativas, mais o adicional no simulado), o saldo da meta em 12 e 24 meses e `reachMonth`, o mês em que o alvo é atingido (nulo sem aporte; mês corrente se já atingido). O aporte sai da sobra: ele MUST NOT alterar o saldo total, e a resposta SHALL trazer `freeAfterContributions = sobra − soma dos aportes`, que pode ser negativo.

#### Scenario: Extra contribution anticipates the goal
- **GIVEN** hoje em "2026-12", meta com alvo "6000.00", disponível "3000.00" e recorrência de aporte "250.00"
- **WHEN** o usuário simula aporte adicional de "250.00"
- **THEN** `reachMonth` vai de "2027-11" para "2027-05"
- **AND** o saldo total projetado não muda

#### Scenario: No contribution
- **GIVEN** meta sem recorrência de aporte e não atingida
- **THEN** `reachMonth` é nulo

#### Scenario: Contributions above the surplus
- **GIVEN** `sobra` "100.00" e aportes somando "250.00"
- **THEN** `freeAfterContributions` é "-150.00"
