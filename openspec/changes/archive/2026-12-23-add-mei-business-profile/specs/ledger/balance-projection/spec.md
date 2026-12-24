# Spec Delta

## MODIFIED Requirements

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
