## Why

O MCP cobre uma fração da API, então o assistente não responde perguntas como "quanto gastei com mercado em 3 meses?" nem corrige um lançamento errado (issue 148). Ampliar a escrita só é aceitável se a pessoa confirmar cada ação.

## What Changes

- Tools de leitura: total por texto e verba, resumo do período, linha do tempo, sugestões, recorrências, assinaturas, renda, renda extra, carteira e alertas, com respostas paginadas e curtas.
- Tools de escrita novas: editar e excluir gasto, registrar aporte, alterar a renda mensal, registrar e excluir renda extra.
- **BREAKING**: toda tool de escrita, inclusive `register_expense`, `create_envelope` e `update_envelope`, passa a exigir confirmação da pessoa pedida pelo próprio servidor MCP. Em apps que não suportam a pergunta, a escrita é bloqueada.
- Opção por agente, na tela web, para permitir escrita e exclusão sem confirmação nesses apps. Desligada por padrão, com aviso do risco; uma sessão de agente não pode ligá-la.
- Resource com o resumo do mês e prompts "resumo mensal" e "onde posso cortar".
- Correção: `update_envelope` passa a enviar `wealthAllocation`.

### Fora do escopo

- Transporte HTTP remoto, OAuth do protocolo e quotas por plano (inclusive bloqueio premium no MCP).
- Arquivar verba, criar ou alterar recorrências e investimentos, importar extrato, aprovações, acerto de contas, fechamento do mês.
- Editar renda extra (a API não tem essa rota).
- Retirar o login por senha da tool `login`.
- Android e desktop: a opção é configurada só na web.

## Capabilities

### New Capabilities
- `mcp/read-tools`: consultas que o assistente pode fazer e o formato enxuto das respostas.
- `mcp/write-tools`: escritas disponíveis e a regra de confirmação.
- `mcp/resources-prompts`: resource de resumo do mês e prompts prontos.

### Modified Capabilities
- `identity/mcp-pairing`: permissão por agente para escrever sem confirmação.
- `ui-web/agentes-mcp`: controle da permissão com aviso e atualização do que o agente pode fazer.

## Impact

- `mcp/` (tools, client, README, testes).
- Backend `identity` (uma coluna, migração, dois endpoints) e `docs/api/openapi.yaml`.
- Web `AgentsPage` e `auth-client`.
- ADR novo, que substitui em parte o ADR-0023 (escopo de tools e proibição de excluir lançamentos e mexer em renda e aportes) e complementa o ADR-0040.
- `docs/privacy/inventario-de-dados.md`: mais dados chegam ao assistente de IA (renda, carteira, linha do tempo).
- A change em andamento da carteira ampliada (issue 147) pode mudar o resumo de investimentos.
