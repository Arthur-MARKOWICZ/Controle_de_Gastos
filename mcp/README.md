# MCP — controle de gastos

Servidor [Model Context Protocol](https://modelcontextprotocol.io) em stdio que
atua como cliente da API REST (`/api/v1`). Decisões: [ADR-023](../docs/decisions/0023-mcp-cliente-rest-stdio.md)
e [ADR-0046](../docs/decisions/0046-escrita-mcp-com-confirmacao.md).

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
| `list_expenses` | Gastos no intervalo, com filtro por texto e verba e total (`matchedTotal`) |
| `list_envelope_expenses` | Gastos de uma verba |
| `get_ledger_summary` | Saldos autoritativos do mês |
| `get_period_summary` / `get_timeline` | Totais do período e linha do tempo |
| `get_expense_suggestions` | Sugestões de gasto |
| `list_recurring_entries` / `list_pending_recurring` | Recorrências e ocorrências pendentes |
| `list_subscriptions` | Assinaturas |
| `get_income` / `list_extra_income` | Renda mensal e renda extra |
| `get_investment_summary` | Carteira |
| `list_alerts` | Alertas |
| `create_envelope` / `update_envelope` | **Escrita:** cria e edita verbas |
| `register_expense` / `update_expense` / `delete_expense` | **Escrita:** registra, edita e exclui gasto |
| `register_contribution` | **Escrita:** registra aporte |
| `update_income` | **Escrita:** altera a renda mensal |
| `register_extra_income` / `delete_extra_income` | **Escrita:** registra e exclui renda extra |

Listas paginadas trazem 20 itens por padrão (até 100) e indicam se há mais.

Resource: `controle-gastos://resumo-do-mes`. Prompts: `resumo-mensal` e `onde-posso-cortar`.

Fora do escopo: perfil além do e-mail, arquivar verba, editar renda extra, recorrências e
investimentos (só consulta), OAuth social dentro do MCP.

## Confirmação antes de escrever

- Toda tool de escrita pergunta à pessoa (*elicitation*) e só grava com o aceite. Sem resposta em
  5 minutos, cancela.
- Se o app de IA não suporta a pergunta, a escrita é bloqueada (`CONFIRMATION_UNAVAILABLE`). O
  agente fica só de leitura.
- Para liberar nesses apps: `/conta/agentes` > Agentes conectados > **Permitir escrita e exclusão
  sem confirmação**. Vem desligada; ligada, o agente cria, altera e exclui sem perguntar. Onde o
  app suporta a pergunta, ela continua. A sessão do login por senha não tem essa opção.
- Se o app aceita a pergunta sozinho (*auto-approve*), a confirmação perde o efeito: desligue isso
  no app.
- A API não bloqueia escritas da sessão do agente: a confirmação é deste servidor. Proteja o
  arquivo de sessão.

### O que ainda não foi testado

A pergunta, o bloqueio e a permissão são cobertos por testes automatizados com um cliente MCP em
memória. Não houve teste com apps de IA reais (nem um que suporta a pergunta, nem um que não
suporta).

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
nem descrições de gastos em logs do host.
As consultas entregam dados financeiros (gastos, renda, carteira, linha do tempo) ao app de IA, que
os trata conforme a política dele. O processo MCP só escreve banner em
**stderr**.
