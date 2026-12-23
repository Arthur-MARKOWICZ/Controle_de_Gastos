# mcp/write-tools Specification

## Purpose
Descreve o que o assistente de IA pode alterar pelo servidor MCP e a confirmação da pessoa exigida antes de qualquer escrita.

## Requirements

### Requirement: Write tools
O MCP SHALL permitir registrar, editar e excluir gasto, registrar aporte, criar e editar verba, alterar a renda mensal e registrar e excluir renda extra. A autorização MUST continuar sendo a da API.

#### Scenario: Editar gasto próprio
- **WHEN** o autor confirma a edição do valor para "45.90"
- **THEN** o gasto passa a ter esse valor

#### Scenario: Terceiro
- **WHEN** quem não é autor nem proprietário pede a exclusão de um gasto
- **THEN** a API recusa e nada muda

#### Scenario: Verba com aprovação
- **WHEN** um participante confirma um gasto que exige aprovação do proprietário
- **THEN** a resposta informa que o gasto ficou pendente

#### Scenario: Alocação de patrimônio
- **WHEN** a pessoa confirma a edição de uma verba com `wealthAllocation` verdadeiro
- **THEN** a alteração é enviada à API

### Requirement: Confirmation before every write
Quando o app de IA suporta perguntar à pessoa, o MCP SHALL mostrar um resumo da ação antes de cada escrita e só executá-la após aceite explícito. O resumo de edição e exclusão MUST usar os dados atuais lidos da API, não o texto informado pelo modelo.

#### Scenario: Aceite
- **WHEN** a pessoa confirma "Excluir gasto de 45.90 em Mercado, 2026-12-12"
- **THEN** o gasto é excluído

#### Scenario: Recusa ou janela fechada
- **WHEN** a pessoa recusa, fecha ou não responde à pergunta
- **THEN** nada é alterado e a tool informa que a ação foi cancelada

#### Scenario: Alvo não encontrado
- **WHEN** o lançamento a excluir não é encontrado
- **THEN** a tool responde erro sem perguntar nem escrever

### Requirement: Blocked without confirmation support
Quando o app de IA não suporta a pergunta e o agente não tem a permissão ligada, o MCP MUST bloquear a escrita, responder `CONFIRMATION_UNAVAILABLE` e indicar a tela de agentes. Falha ao consultar a permissão MUST bloquear.

#### Scenario: App sem suporte
- **WHEN** um agente sem a permissão tenta registrar um gasto
- **THEN** nada é registrado e a resposta explica onde liberar

#### Scenario: Permissão indisponível
- **WHEN** a consulta da permissão falha
- **THEN** nada é alterado

### Requirement: Opt-in skips confirmation
Quando o app não suporta a pergunta e a permissão do agente está ligada, o MCP SHALL executar a escrita, inclusive exclusão, sem perguntar. Em apps com suporte, a pergunta MUST continuar mesmo com a permissão ligada.

#### Scenario: Exclusão liberada
- **WHEN** um agente com a permissão, num app sem suporte, pede a exclusão de um gasto próprio
- **THEN** o gasto é excluído

#### Scenario: App com suporte
- **WHEN** um agente com a permissão roda num app que suporta a pergunta
- **THEN** a pergunta é feita
