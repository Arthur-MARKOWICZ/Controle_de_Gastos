## ADDED Requirements

### Requirement: Per-agent unconfirmed writes permission
Cada sessão de agente SHALL ter a permissão de escrever sem confirmação, desligada ao parear. Só o titular, por sessão que não seja `MCP`, MUST poder ligar ou desligar. A lista de agentes MUST informar o valor.

#### Scenario: Titular liga
- **WHEN** o titular liga a permissão de um agente próprio
- **THEN** a API responde `204` e a lista passa a mostrar a permissão ligada

#### Scenario: Agente tenta se liberar
- **WHEN** uma sessão `MCP` tenta alterar a permissão
- **THEN** a API responde `403`

#### Scenario: Agente de terceiro
- **WHEN** o titular informa a sessão de outra pessoa, inexistente ou revogada
- **THEN** a API responde `404`

#### Scenario: Novo pareamento
- **WHEN** um agente é pareado de novo
- **THEN** a permissão começa desligada

### Requirement: Agent reads its own permission
Uma sessão autenticada SHALL poder consultar a própria permissão. Sessões que não são `MCP` MUST receber desligada.

#### Scenario: Login por senha
- **WHEN** uma sessão `WEB` consulta a própria permissão
- **THEN** a resposta indica desligada
