# MCP — controle de gastos

Servidor [Model Context Protocol](https://modelcontextprotocol.io) em stdio que
atua como cliente da API REST (`/api/v1`). Decisão: [ADR-023](../docs/decisions/0023-mcp-cliente-rest-stdio.md).

## Autenticação (pareamento)

Decisão: [ADR-0040](../docs/decisions/0040-pareamento-de-agentes-mcp.md). A senha
nunca passa pelo terminal nem pelo agente, e quem entrou só por Google ou GitHub
também consegue conectar.

1. Configure só a URL da API no host MCP (o passo a passo por host está em
   `/conta/agentes` no app web).
2. **Recomendado:** peça ao agente a tool `login` sem argumentos, ou rode no terminal:

```bash
cd mcp
CONTROLE_GASTOS_API_BASE_URL=https://gastos.arthurmlopes.systems pnpm auth-pair
```

3. O comando (ou a tool) mostra um **código** (`ABCD-2345`) e um **link**
   (`/conta/agentes?codigo=ABCD-2345`). Abra o link logado no app, confira o
   rótulo do dispositivo e toque em **Autorizar**. Só autorize pedidos que você
   mesmo iniciou. O pedido vale 10 minutos.
4. Access (1 h) + refresh (90 dias ociosos) ficam em
   `~/.config/controle-gastos/mcp-session.json` (ou `CONTROLE_GASTOS_SESSION_PATH`),
   modo `0600`. Revogue agentes em `/conta/agentes`.
5. Em `401`, o cliente renova via `/auth/refresh` e repete a chamada uma vez.
   Erro de rede ou `5xx` na renovação **mantém** a sessão e as tools respondem
   `TEMPORARY_ERROR`; só `400`/`401` do refresh apagam a sessão e levam a `AUTH_REQUIRED`.
   Dois processos MCP usando o mesmo arquivo serializam a renovação por lock.
6. Alternativa por senha: `pnpm auth-login` (não `pnpm login`, que é do npm) ou a
   tool `login` com e-mail e senha (a senha passa pelo contexto do agente; evite). Essa via emite sessão `WEB`: prazos web,
   fora da lista de agentes e sem revogação pela tela.
   Se a API pedir MFA, o CLI solicita o código TOTP.

As tools e o CLI **não** devolvem tokens nem ecoam a senha.

## Tools

| Tool | Ação |
|---|---|
| `login` / `verify_mfa` / `logout` / `auth_status` | Sessão local (`login` sem argumentos inicia o pareamento) |
| `get_user_email` | Consulta **somente** o e-mail da conta |
| `list_envelopes` / `get_envelope` | Lista e detalha verbas |
| `create_envelope` / `update_envelope` | Cria e edita verbas |
| `list_expenses` | Histórico de gastos no intervalo |
| `list_envelope_expenses` | Gastos de uma verba |
| `get_ledger_summary` | Saldos autoritativos do mês |
| `register_expense` | Registra gasto (`EXPENSE`) |

Fora do escopo: mutação/consulta de perfil além do e-mail, editar/excluir
lançamentos, aportes, renda, arquivar verba, OAuth social dentro do MCP.

## Configuração

```bash
cd mcp
cp .env.example .env   # ou exporte as variáveis no host MCP
pnpm install
pnpm test
pnpm build
```

Variáveis:

- `CONTROLE_GASTOS_API_BASE_URL` — origem HTTP(S) da API (obrigatória)
- `CONTROLE_GASTOS_SESSION_PATH` — arquivo de sessão (opcional)
- `CONTROLE_GASTOS_WEB_BASE_URL` — origem do app web para o link de aprovação (opcional; padrão = a URL da API, que no deploy é o mesmo domínio)
- `CONTROLE_GASTOS_AGENT_LABEL` — rótulo mostrado ao aprovar (opcional; padrão "Agente MCP em <host>")

## Cursor (`mcp.json`)

```json
{
  "mcpServers": {
    "controle-gastos": {
      "command": "node",
      "args": ["/caminho/absoluto/para/controle_gastos/mcp/dist/index.js"],
      "env": {
        "CONTROLE_GASTOS_API_BASE_URL": "https://SEU_SUBDOMINIO"
      }
    }
  }
}
```

Depois de conectar o servidor, rode `pnpm auth-pair` no terminal ou peça ao
agente a tool `login` (sem argumentos) e autorize o código na tela web. Em desenvolvimento sem build: `"command": "pnpm"`,
`"args": ["--dir", ".../mcp", "exec", "tsx", "src/index.ts"]`.

## Privacidade

Não registre tokens, Authorization, cookies, senhas, e-mail em falhas de auth
nem descrições de gastos em logs do host. O processo MCP só escreve banner em
**stderr**.
