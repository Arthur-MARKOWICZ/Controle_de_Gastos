# pairing-login Specification

## Purpose

Descreve como o servidor MCP e o CLI autenticam por pareamento, preservam o login por senha e renovam a sessão com tolerância a falhas transitórias.

## Requirements

### Requirement: Pair through the CLI
O CLI `pnpm auth-pair` SHALL iniciar um pareamento, exibir o código de usuário e o link da página de aprovação já com o código (`/conta/agentes?codigo=ABCD-1234`), fazer polling respeitando o intervalo informado e salvar a sessão no arquivo local com modo `0600` ao ser aprovado. O CLI MUST NOT pedir nem ecoar senha e MUST NOT imprimir tokens nem o segredo de dispositivo.

#### Scenario: Pareamento aprovado
- **WHEN** o usuário aprova o código na tela web
- **THEN** o CLI salva a sessão e informa que o agente está conectado

#### Scenario: Pareamento recusado
- **WHEN** o titular recusa o código na tela
- **THEN** o CLI encerra informando que o pedido foi recusado, sem salvar sessão

#### Scenario: Pareamento expirado
- **WHEN** o código expira sem aprovação
- **THEN** o CLI encerra com mensagem pedindo para iniciar de novo, sem salvar sessão

### Requirement: Login tool starts a pairing
A tool `login` sem credenciais SHALL iniciar um pareamento e devolver ao agente apenas o código de usuário e o link de aprovação com o código. As tools autenticadas MUST responder `AUTH_REQUIRED` indicando o pareamento quando não houver sessão. Tools e CLI MUST NOT devolver tokens, senha nem segredo de dispositivo.

#### Scenario: Sem sessão
- **WHEN** uma tool autenticada é chamada sem sessão salva
- **THEN** a resposta é `AUTH_REQUIRED` com instrução de parear

### Requirement: Password login preserved
`pnpm auth-login` e a tool `login` com e-mail e senha SHALL continuar funcionando como antes. A sessão emitida por esse caminho mantém o cliente `WEB` e seus prazos, não aparece na lista de agentes e não é revogável pela tela de agentes.

#### Scenario: Login por senha
- **WHEN** o usuário usa `pnpm auth-login` com credenciais válidas
- **THEN** a sessão é salva como antes, com os prazos do cliente `WEB`

### Requirement: Refresh tolerant to transient failures
O cliente MUST limpar a sessão local somente quando o refresh for rejeitado de forma definitiva (`400` ou `401`). Erro de rede ou resposta `5xx` MUST preservar a sessão e responder erro temporário, sem pedir novo pareamento. Renovações concorrentes de processos MCP distintos MUST NOT invalidar a sessão uma da outra.

#### Scenario: Erro de rede no refresh
- **GIVEN** um access token expirado
- **WHEN** o refresh falha por erro de rede
- **THEN** a sessão local é mantida e a tool responde erro temporário

#### Scenario: Refresh rejeitado
- **WHEN** o refresh responde `401`
- **THEN** a sessão local é apagada e a tool responde `AUTH_REQUIRED`

#### Scenario: Dois processos renovando
- **GIVEN** dois processos MCP com a mesma sessão e access expirado
- **WHEN** ambos renovam ao mesmo tempo
- **THEN** ambos seguem autenticados e a sessão não é revogada
