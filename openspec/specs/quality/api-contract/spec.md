# quality/api-contract Specification

## Purpose
Garantir que o contrato HTTP público seja gerado a partir do código do backend e que qualquer divergência entre contrato versionado e código reprove a verificação.

## Requirements

### Requirement: Contract generated from backend code
O backend SHALL produzir o documento OpenAPI de todos os endpoints de `/api/v1` a partir do próprio código, incluindo dinheiro como string decimal com duas casas e erros como `application/problem+json`.

#### Scenario: Endpoint novo aparece no contrato
- **WHEN** um controller ganha um endpoint em `/api/v1`
- **THEN** o contrato gerado contém a operação com método, path, parâmetros e respostas

#### Scenario: Valor monetário
- **WHEN** um DTO expõe dinheiro
- **THEN** o contrato o descreve como `{ amount: string, currency: "BRL" }`, nunca como número

### Requirement: Versioned contract snapshot
`docs/api/openapi.yaml` SHALL ser o snapshot do contrato gerado, commitado no repositório, e MUST ser atualizado por um comando de regeneração documentado, nunca editado à mão.

#### Scenario: Regenerar o snapshot
- **WHEN** o desenvolvedor executa o comando de regeneração
- **THEN** `docs/api/openapi.yaml` passa a refletir o contrato gerado do código atual

### Requirement: Divergence fails verification
A verificação do backend MUST reprovar quando o contrato gerado diferir do snapshot versionado, indicando o comando de regeneração.

#### Scenario: Código mudou sem regenerar
- **GIVEN** um endpoint alterado sem atualização do snapshot
- **WHEN** a verificação do backend roda
- **THEN** ela reprova e informa que o snapshot está desatualizado

#### Scenario: Contrato em dia
- **WHEN** o snapshot é idêntico ao contrato gerado
- **THEN** a verificação de contrato passa

### Requirement: Documentation endpoint not exposed in production
O endpoint que serve o contrato em execução MUST NOT estar habilitado no perfil de produção.

#### Scenario: Produção
- **WHEN** o backend sobe com o perfil de produção
- **THEN** requisições ao endpoint de documentação não retornam o contrato

#### Scenario: Teste de contrato
- **WHEN** o teste de contrato roda
- **THEN** o contrato obtido não contém dados pessoais
