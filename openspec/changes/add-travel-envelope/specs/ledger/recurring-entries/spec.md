# Spec Delta

## ADDED Requirements

### Requirement: Travel does not accept recurring entries
A API MUST recusar com `400` a criação de recorrência em verba `TRAVEL`, e a detecção de assinaturas MUST ignorar gastos de viagem.

#### Scenario: Recorrência em viagem
- **WHEN** o proprietário cria uma recorrência em uma viagem
- **THEN** a API responde 400 e nada é criado

#### Scenario: Gastos repetidos em viagem
- **GIVEN** gastos "Hotel" iguais em meses seguidos dentro de uma viagem
- **WHEN** as sugestões de assinatura são consultadas
- **THEN** "Hotel" não é sugerido
