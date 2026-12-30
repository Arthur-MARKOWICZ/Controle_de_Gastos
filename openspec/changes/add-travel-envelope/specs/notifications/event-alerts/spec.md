# Spec Delta

## ADDED Requirements

### Requirement: Alerta de viagem acima do planejado
Quando um lançamento ou a mudança do planejado levar o total de uma viagem de dentro para acima do planejado, o sistema SHALL criar para o dono um alerta `NEGATIVE_BALANCE`, com as mesmas preferências e privacidade do saldo negativo. Voltar para dentro do planejado SHALL resolver o alerta. Viagem sem planejado MUST NOT gerar esse alerta.

#### Scenario: Cruza o planejado
- **GIVEN** uma viagem com planejado `"1500.00"` e gastos de `"1450.00"`
- **WHEN** um gasto de `"270.00"` é registrado
- **THEN** o dono tem um alerta ativo `NEGATIVE_BALANCE`, sem valores nem moeda

#### Scenario: Texto do alerta
- **GIVEN** uma viagem criada em dezembro que passa do planejado em fevereiro
- **WHEN** o dono vê o alerta na web, no Android ou no desktop
- **THEN** o texto diz que a viagem passou do planejado, sem citar mês nem saldo negativo
- **AND** `GET /api/v1/alerts` traz `envelopePurpose` `TRAVEL`, sem valor nem moeda

#### Scenario: Redução do planejado e aprovação simultâneas
- **WHEN** o dono reduz o planejado e aprova um gasto ao mesmo tempo, e o total final excede o planejado
- **THEN** existe um alerta ativo

#### Scenario: Já estava acima
- **GIVEN** uma viagem já acima do planejado
- **WHEN** outro gasto é registrado, mesmo em outro mês
- **THEN** nenhum alerta novo é criado

#### Scenario: Planejado aumentado
- **GIVEN** um alerta ativo de viagem acima do planejado
- **WHEN** o proprietário aumenta ou remove o planejado e o total deixa de excedê-lo
- **THEN** o alerta fica resolvido

#### Scenario: Planejado reduzido
- **GIVEN** uma viagem com gastos de `"900.00"` e planejado `"1000.00"`
- **WHEN** o proprietário reduz o planejado para `"800.00"`
- **THEN** o dono tem um alerta ativo `NEGATIVE_BALANCE`

#### Scenario: Sem planejado
- **WHEN** gastos são registrados em viagem sem planejado
- **THEN** nenhum alerta `NEGATIVE_BALANCE` é criado
