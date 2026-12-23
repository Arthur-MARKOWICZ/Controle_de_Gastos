# mcp/resources-prompts Specification

## Purpose
Descreve o resumo do mês exposto como resource e os prompts prontos do servidor MCP.

## Requirements

### Requirement: Month summary resource
O MCP SHALL expor um resource com o resumo do mês corrente das verbas visíveis à pessoa.

#### Scenario: Ler o resumo
- **WHEN** o app lê o resource com sessão válida
- **THEN** recebe os saldos autoritativos do mês

#### Scenario: Sem sessão
- **WHEN** o resource é lido sem sessão
- **THEN** a resposta é o erro `AUTH_REQUIRED`

### Requirement: Ready prompts
O MCP SHALL oferecer os prompts "resumo mensal" e "onde posso cortar", que orientam o assistente a consultar dados e MUST NOT pedir escrita.

#### Scenario: Listar prompts
- **WHEN** o app lista os prompts
- **THEN** os dois aparecem com descrição
