# mcp/typed-api-client Specification

## Purpose
Garantir que o cliente HTTP do MCP derive seus tipos do contrato versionado, de modo que divergência com a API seja detectada em compilação e não em execução.

## Requirements

### Requirement: Client types derived from the contract
Os tipos de requisição e resposta das rotas consumidas pelo MCP SHALL ser gerados de `docs/api/openapi.yaml`, não declarados à mão.

#### Scenario: Gerar tipos
- **WHEN** o comando de geração do MCP roda
- **THEN** o arquivo de tipos gerado reflete o contrato versionado

### Requirement: Incompatible contract change breaks the build
Uma mudança incompatível no contrato (campo removido, renomeado ou com tipo alterado) em rota usada pelo MCP MUST quebrar a checagem de tipos do MCP.

#### Scenario: Campo renomeado no contrato
- **GIVEN** o snapshot regenerado com um campo renomeado numa rota consumida
- **WHEN** a verificação do MCP roda
- **THEN** a checagem de tipos reprova apontando o uso desatualizado

### Requirement: Generated types in sync with the contract
A verificação do MCP MUST reprovar quando o arquivo de tipos commitado diferir do gerado a partir do contrato atual.

#### Scenario: Tipos defasados
- **WHEN** o contrato muda e os tipos do MCP não são regenerados
- **THEN** a verificação reprova indicando o comando de geração

### Requirement: Existing behavior preserved
A migração SHALL manter o comportamento da sessão (refresh em 401, sem registrar tokens, cookies, senhas ou corpos) e as respostas das tools do MCP.

#### Scenario: Refresh em 401
- **WHEN** uma rota responde 401 com refresh válido
- **THEN** o cliente renova a sessão e repete a requisição uma única vez, como antes
