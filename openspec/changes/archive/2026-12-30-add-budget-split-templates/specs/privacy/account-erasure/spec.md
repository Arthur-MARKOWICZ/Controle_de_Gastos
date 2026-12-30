## ADDED Requirements

### Requirement: Exclusão da conta apaga a divisão de renda salva
A exclusão da conta SHALL apagar a divisão salva e suas partes, sem afetar as de outras pessoas.

#### Scenario: Conta excluída
- **GIVEN** duas pessoas com divisão salva
- **WHEN** uma exclui a conta
- **THEN** a divisão dela deixa de existir e a da outra permanece
