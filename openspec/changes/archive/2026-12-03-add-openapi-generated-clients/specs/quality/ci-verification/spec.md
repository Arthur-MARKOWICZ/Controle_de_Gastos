# Spec Delta

## ADDED Requirements

### Requirement: API contract verified in the pull request workflow
O workflow de pull request SHALL verificar que o snapshot do contrato bate com o código do backend e que os tipos gerados do cliente piloto (MCP) batem com o snapshot, reprovando em qualquer divergência.

#### Scenario: Backend alterado sem regenerar o contrato
- **WHEN** um pull request muda um endpoint sem atualizar `docs/api/openapi.yaml`
- **THEN** o job do backend reprova pela verificação de contrato

#### Scenario: Contrato alterado sem regenerar tipos do MCP
- **WHEN** um pull request muda o snapshot sem regenerar os tipos do MCP
- **THEN** o job do MCP reprova pela verificação de tipos gerados
