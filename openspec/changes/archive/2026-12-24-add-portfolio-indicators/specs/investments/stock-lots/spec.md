# Spec Delta

## ADDED Requirements

### Requirement: Lot backing a sale cannot be deleted
A exclusão de um lote que deixaria alguma venda do titular sem quantidade comprada suficiente na sua data MUST responder 409, sem excluir nada.

#### Scenario: Deleting a sold lot
- **GIVEN** um lote de 100 PETR4 e uma venda de 40
- **WHEN** o titular exclui o lote
- **THEN** a resposta é 409 e o lote permanece
