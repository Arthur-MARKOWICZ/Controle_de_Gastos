# Spec Delta

## ADDED Requirements

### Requirement: Foreign currency trips are not suggested
Como `suggestedAmount` é em BRL, a lista MUST omitir viagens em outra moeda. Viagens ativas em BRL SHALL seguir a regra comum.

#### Scenario: Viagem em euro domina o histórico
- **GIVEN** a maioria dos gastos recentes do titular está em uma viagem em EUR
- **WHEN** ele pede sugestões
- **THEN** a viagem não aparece na lista

#### Scenario: Viagem em BRL
- **GIVEN** uma viagem ativa em BRL com gastos frequentes
- **WHEN** o titular pede sugestões
- **THEN** ela pode aparecer como qualquer verba
