# mcp-pairing Specification

## Purpose

Descreve o pareamento de agentes de IA (MCP) por código aprovado na tela web, o tipo de cliente da sessão e seus prazos próprios, e a listagem e revogação de agentes (ADR-0040).

## Requirements

### Requirement: Start a pairing
`POST /api/v1/auth/agent/pairings` SHALL aceitar um rótulo de dispositivo, sem exigir sessão, e responder `201` com um código de usuário curto (formato `ABCD-1234`), um segredo de dispositivo, o tempo de vida e o intervalo mínimo de polling. O pareamento MUST expirar em 10 minutos. O código de usuário e o segredo MUST ser armazenados apenas como hash.

#### Scenario: Pareamento criado
- **WHEN** o MCP envia o rótulo "Cursor em notebook"
- **THEN** a API responde `201` com `userCode`, `deviceSecret`, `expiresIn` e `interval`
- **AND** nenhum token de sessão é emitido

#### Scenario: Rótulo ausente
- **WHEN** o corpo não traz rótulo
- **THEN** a API responde `400` com código `INVALID_REQUEST`

### Requirement: Approve a pairing from a web session
`POST /api/v1/auth/agent/pairings/approve` SHALL exigir sessão autenticada e aprovar o pareamento do código informado, vinculando-o ao titular logado. Código desconhecido, expirado ou já usado MUST responder `400` com a mesma mensagem nos três casos. Tentativas inválidas MUST ser limitadas por titular e por IP no mesmo padrão do login.

#### Scenario: Aprovação válida
- **GIVEN** um pareamento pendente e o titular A logado na web
- **WHEN** A aprova o código
- **THEN** a API responde `204` e o pareamento fica vinculado a A

#### Scenario: Sem sessão
- **WHEN** a aprovação chega sem sessão
- **THEN** a API responde `401`

#### Scenario: Código inválido
- **WHEN** A envia um código desconhecido, expirado ou já aprovado
- **THEN** a API responde `400` com a mesma mensagem, sem indicar qual dos casos ocorreu

#### Scenario: Excesso de tentativas
- **WHEN** o limite de tentativas inválidas é excedido
- **THEN** a API responde `429` e não avalia novos códigos até a janela passar

### Requirement: Inspect and deny a pairing from a web session
`GET /api/v1/auth/agent/pairings/{userCode}` SHALL exigir sessão e devolver apenas rótulo, data do pedido e expiração de um pareamento pendente, sem segredos. `POST /api/v1/auth/agent/pairings/deny` SHALL exigir sessão e invalidar o pareamento pendente do código; o MCP que consulta depois MUST receber `ACCESS_DENIED` sem sessão. Código desconhecido, expirado, usado ou negado MUST responder `404` com a mesma mensagem, e as duas rotas MUST compartilhar o limite de tentativas da aprovação.

#### Scenario: Consultar pendente
- **GIVEN** um pareamento pendente e o titular A logado
- **WHEN** A consulta o código
- **THEN** a API responde `200` com rótulo, data do pedido e expiração, sem `deviceSecret`

#### Scenario: Recusar
- **WHEN** A nega o pareamento
- **THEN** a API responde `204` e o resgate seguinte do MCP responde `ACCESS_DENIED`

#### Scenario: Código inválido
- **WHEN** A consulta um código desconhecido, expirado, usado ou negado
- **THEN** a API responde `404` com a mesma mensagem nos quatro casos

### Requirement: Only a web session manages pairings
Aprovar, consultar e recusar um pareamento MUST exigir uma sessão que não seja do cliente `MCP`. Uma sessão `MCP` MUST receber `403` nessas três rotas.

#### Scenario: Sessão MCP tenta aprovar
- **GIVEN** um pareamento pendente e uma sessão `MCP` ativa do titular A
- **WHEN** a sessão `MCP` tenta aprovar, consultar ou recusar o código
- **THEN** a API responde `403` e o pareamento permanece pendente

### Requirement: Redeem an approved pairing once
`POST /api/v1/auth/agent/pairings/token` SHALL aceitar o segredo de dispositivo. Enquanto pendente, MUST responder `400` com código `AUTHORIZATION_PENDING`; polling mais rápido que o intervalo MUST responder `429` com `SLOW_DOWN`. Após aprovado, MUST emitir uma sessão `MCP` do titular aprovador (`accessToken`, `tokenType` `Bearer`, `expiresIn`, `refreshToken` e nome do cookie de refresh) e marcar o pareamento como consumido. Resgate repetido ou após expirar MUST falhar sem emitir sessão.

#### Scenario: Ainda pendente
- **WHEN** o MCP consulta antes da aprovação
- **THEN** a API responde `400` com `AUTHORIZATION_PENDING`

#### Scenario: Resgate após aprovação
- **GIVEN** um pareamento aprovado por A
- **WHEN** o MCP envia o segredo de dispositivo
- **THEN** a API responde `200` com uma sessão de A de cliente `MCP` e rótulo do dispositivo

#### Scenario: Segredo reutilizado
- **WHEN** o mesmo segredo é enviado de novo após o resgate
- **THEN** a API responde `400` e nenhuma sessão nova é emitida

#### Scenario: Pareamento expirado
- **WHEN** o segredo é enviado após o tempo de vida
- **THEN** a API responde `400` com `PAIRING_EXPIRED` e nenhuma sessão é emitida

### Requirement: Session client kind and MCP lifetimes
Toda sessão MUST registrar o tipo de cliente (`WEB`, `MOBILE` ou `MCP`) e um rótulo opcional. Sessões `MCP` SHALL usar access token de 1 hora e refresh ocioso de 90 dias, configuráveis, mantendo a rotação do refresh e o limite absoluto de sessão. Sessões `WEB` e `MOBILE` MUST manter os prazos atuais.

#### Scenario: Prazos do MCP
- **WHEN** uma sessão `MCP` é emitida
- **THEN** `expiresIn` é de 3600 segundos e o refresh só expira após 90 dias sem uso

#### Scenario: Prazos do web preservados
- **WHEN** um titular faz login pela web
- **THEN** `expiresIn` segue em 900 segundos e o refresh ocioso em 30 dias

### Requirement: List and revoke agent sessions
`GET /api/v1/auth/agent/sessions` SHALL listar apenas as sessões `MCP` ativas do titular logado, com rótulo, criação e último uso, sem expor segredos. `DELETE /api/v1/auth/agent/sessions/{id}` SHALL revogar a sessão com motivo próprio, e a revogação MUST valer na próxima chamada com o access token dessa sessão. Um terceiro MUST NOT listar nem revogar sessões de outro titular.

#### Scenario: Listar somente do titular
- **GIVEN** sessões `MCP` de A e de B e uma sessão `WEB` de A
- **WHEN** A lista as sessões de agentes
- **THEN** a resposta contém apenas as sessões `MCP` de A

#### Scenario: Revogar
- **WHEN** A revoga uma sessão `MCP` sua
- **THEN** a API responde `204` e o access token dela passa a responder `401`

#### Scenario: Terceiro
- **WHEN** B tenta revogar a sessão `MCP` de A
- **THEN** a API responde `404`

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
