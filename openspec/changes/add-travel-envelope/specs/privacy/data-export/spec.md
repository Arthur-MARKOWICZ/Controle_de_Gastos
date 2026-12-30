# Spec Delta

## ADDED Requirements

### Requirement: Cópia inclui os dados da viagem
A exportação SHALL incluir, em cada verba, a moeda e, em viagens, planejado e datas. Lançamentos, pendências e acertos do titular SHALL identificar a moeda.

#### Scenario: Proprietário de viagem em euro
- **GIVEN** o titular tem uma viagem em EUR com planejado "1500.00" e um gasto de "40.00"
- **WHEN** ele exporta
- **THEN** a cópia traz a viagem com moeda EUR, planejado e datas, e o gasto de "40.00" em EUR

#### Scenario: Terceiro
- **WHEN** quem não tem relação com a viagem exporta os próprios dados
- **THEN** nada dela aparece
