# Design

## Context

See `proposal.md`. A exclusão já anonimiza a conta (ADR-0023) e apaga dados próprios, mas `AccountClosureService.closeAccount` só aceita senha. OAuth hoje cobre login, vínculo e handoff mobile (ADR-0020); o ADR-0020 deixou step-up fora de escopo.

## Goals / Non-Goals

**Goals:**

- Reautenticação reforçada na exclusão, com senha ou prova OAuth.
- Prova curta, de uso único, ligada a `userId` e `sessionId`.
- UI Web e Android com confirmação `EXCLUIR` e aviso de acertos em verbas de terceiros.

**Non-Goals:**

- MFA/TOTP na exclusão.
- Desktop, MCP, página `/privacidade`, backups.
- Novo módulo Spring.

## Decisions

### 1. Corpo da exclusão: `password` ou `reauthToken`

- **Escolha:** `DELETE /api/v1/privacy/account` com JSON `{ "password": "..." }` **ou** `{ "reauthToken": "..." }`. Exatamente um dos dois.
- Conta com senha: só `password`. Conta sem senha: só `reauthToken`.
- **Por quê:** preserva o contrato atual para quem tem senha e destrava contas sociais.
- **Alternativa rejeitada:** obrigar senha após OAuth — contradiz a issue.

### 2. Finalidade `REAUTH` no state OAuth

- **Escolha:** `oauth_authorization_state.purpose` (`LOGIN` | `LINK` | `REAUTH`) e `session_id` preenchido só em `REAUTH`. `linking_user_id` guarda o titular autenticado.
- Início autenticado: `POST /api/v1/auth/oauth/{provider}/reauth-url` com `{ "client": "web" | "mobile" }`.
- Callback: o `provider_user_id` MUST pertencer ao mesmo titular do state; não cria conta, não inicia sessão e não vincula provedor.
- **Por quê:** o `authorize-url` autenticado hoje significa vínculo; misturar reauth ali quebraria o fluxo de conectar conta.

### 3. Prova `reauthToken`

- Tabela `oauth_reauth_proof`: hash SHA-256, `user_id`, `session_id`, TTL 5 minutos, uso único.
- Web: callback redireciona para `/configuracoes?reauthToken=...`; a página guarda o valor em memória e remove o query param.
- Mobile: callback emite handoff com `purpose=REAUTH`; App Link usa `reauthCode`; `POST /api/v1/auth/oauth/mobile-reauth-handoff` autenticado devolve `{ reauthToken, expiresIn }` sem nova sessão.
- Consumo na exclusão exige o mesmo `userId` e a mesma sessão (`sid` do JWT).

### 4. Rate limit e CSRF

- Reusar `state` hasheado e o limite de callback OAuth (`AuthAttemptService`) no callback e no resgate do handoff de reauth, no mesmo critério de `authorize-url` / `start` (o início só emite `state`; o abuso é contido na conclusão).
- Falhas de `REAUTH` não revertem o consumo do `state` nem o registro de `auth_attempt`.
- Token bruto nunca entra em log.
- Erro de `REAUTH` na Web volta para `/configuracoes?reauthError=oauth_failed`; no mobile, para o App Link com `error=oauth_failed`.

### 5. Modulith

- `privacy` chama `AccountClosureService.closeAccount` / `closeAccountWithReauth`. Não importa repositórios de `identity`.

## Risks / Trade-offs

- Token na URL de retorno da Web: TTL curto, uso único e remoção imediata do query param.
- Conta com senha e provedor vinculado continua usando senha, mesmo que o titular prefira OAuth.

## Migration Plan

- Flyway `V49` adiciona colunas e a tabela da prova. Sem backfill de contas já excluídas.

## Open Questions

- Nenhuma: o escopo da issue #179 está fechado.
