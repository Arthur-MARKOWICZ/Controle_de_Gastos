## Why

Conectar um agente de IA ao app hoje exige clonar o repositório, rodar `pnpm auth-login` e digitar senha e TOTP no terminal (ou, pior, passar a senha pelo contexto do agente com a tool `login`). Quem entrou por Google ou GitHub não tem senha e não consegue autenticar o MCP. Além disso, o MCP volta a pedir login quando o usuário fica uns dias sem usar.

## What Changes

- Nova página web `/conta/agentes` com passo a passo por host MCP (Cursor, Claude Desktop, Claude Code), snippet de `mcp.json` com a URL da API já preenchida e a lista de agentes conectados.
- Autorização por **código de pareamento** (estilo device flow): o MCP pede um código curto, o usuário o confere e aprova na tela web já autenticada, e o MCP recebe a sessão por polling com um segredo de dispositivo. A senha nunca passa pelo terminal nem pelo agente.
- A sessão ganha o tipo de cliente (`WEB`, `MOBILE`, `MCP`) e um rótulo (ex.: "Cursor em notebook"). Sessões de agente podem ser listadas e revogadas.
- Sessões `MCP` usam prazos próprios mais longos: access token de 1 h e refresh ocioso de 90 dias (hoje 15 min e 30 dias).
- O MCP passa a usar o pareamento como caminho recomendado (CLI `pnpm auth-pair` e tool `login` que devolve o código a aprovar) e a tratar falha transitória de refresh sem apagar a sessão.
- ADR novo que revisa o ADR-023 (que proibia OAuth social no MCP): o pareamento cobre quem não tem senha, sem o MCP falar com provedores sociais.
- `pnpm auth-login` e a tool `login` por senha continuam funcionando.

## Capabilities

### New Capabilities
- `identity/mcp-pairing`: emissão, aprovação, resgate, expiração, limite de tentativas, tipo de cliente da sessão, prazos próprios do MCP, listagem e revogação.
- `mcp/pairing-login`: comportamento do servidor MCP e do CLI no pareamento e na renovação tolerante a falhas transitórias.
- `ui-web/agentes-mcp`: página de configuração, tela de aprovar o código e lista de agentes conectados.

### Modified Capabilities
<!-- nenhuma: os requisitos de mcp/typed-api-client não mudam -->

## Impact

- Backend (`identity`): nova tabela de pareamento, coluna de cliente e rótulo em `auth_session`, endpoints novos, propriedades `app.auth.mcp.*`, migration.
- `docs/api/openapi.yaml` e tipos gerados do MCP e do web.
- Web: nova rota, entrada em `/conta/seguranca` ou menu da conta.
- MCP: novo comando de pareamento, ajuste em `login` e no cliente de renovação.
- ADRs: novo ADR; ADR-023 recebe nota de superação parcial.
- Fora do escopo: Android e desktop (sem tela de agentes), escopos granulares de permissão (o MCP segue limitado ao que o ADR-023 permite), publicação do MCP como pacote `npx`, OAuth social dentro do MCP.
