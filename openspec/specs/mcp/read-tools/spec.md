# mcp/read-tools Specification

## Purpose
Descreve as consultas que o assistente de IA pode fazer pelo servidor MCP e como as respostas ficam curtas o bastante para o contexto do modelo.

## Requirements

### Requirement: Total by text and envelope
A consulta de gastos SHALL aceitar período, texto e verba e devolver o total de todos os lançamentos que casam com o filtro, além de uma página de itens. O total MUST vir da API, sem soma no MCP.

#### Scenario: Gasto com mercado em três meses
- **WHEN** o assistente consulta de 2026-10-01 a 2026-12-31 com o texto "mercado"
- **THEN** recebe o total como string decimal, por exemplo "1234.50", e apenas a primeira página de itens

#### Scenario: Verba de terceiro
- **WHEN** o filtro usa uma verba à qual a pessoa não tem acesso
- **THEN** nenhum lançamento dessa verba aparece nem entra no total

### Requirement: Read tools cover the account
O MCP SHALL oferecer consultas de resumo do período (totais por mês e por finalidade), linha do tempo, sugestões de gasto, recorrências e ocorrências pendentes, assinaturas, renda mensal, renda extra, resumo de investimentos e alertas. Cada uma MUST respeitar a autorização da API.

#### Scenario: Participante consulta verba compartilhada
- **WHEN** um participante consulta as recorrências de uma verba compartilhada
- **THEN** recebe exatamente o que a API devolve a ele

#### Scenario: Sem sessão
- **WHEN** uma consulta é chamada sem sessão
- **THEN** a resposta é `AUTH_REQUIRED`

### Requirement: Lean responses
Consultas paginadas SHALL devolver no máximo 20 itens por padrão e 100 a pedido, informando se há mais.

#### Scenario: Lista grande
- **WHEN** há 300 lançamentos no período e nenhum tamanho é informado
- **THEN** vêm 20 itens e a indicação de que há mais
