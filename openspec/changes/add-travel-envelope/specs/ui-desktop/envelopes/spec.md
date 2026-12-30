# Spec Delta

## ADDED Requirements

### Requirement: Travel envelopes in the desktop client
O cliente SHALL listar viagens com a natureza "Viagem", total gasto na moeda da viagem e, havendo planejado, quanto resta ou passou. Ao registrar gasto em viagem, MUST usar a moeda dela. O cliente MUST NOT oferecer criar ou editar viagem.

#### Scenario: Viagem em euro
- **GIVEN** uma viagem em EUR com gasto "1720.00" e planejado "1500.00"
- **WHEN** a pessoa abre Verbas
- **THEN** vê € 1.720,00 e o texto de que passou € 220,00

#### Scenario: Registrar gasto
- **WHEN** a pessoa registra "40.00" nessa viagem
- **THEN** o gasto é enviado em EUR

#### Scenario: Terceiro
- **WHEN** quem não é dono nem participante abre Verbas
- **THEN** a viagem não aparece
