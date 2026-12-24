# Proposal

## Why

O endpoint `DELETE /api/v1/privacy/account` já existe, mas a Web e o Android não oferecem o fluxo de exclusão. Além disso, a API exige senha, o que impede contas criadas só com Google ou GitHub de exercer o direito de eliminação sem cadastrar senha (issue #179). A política de privacidade e o ADR-0003 exigem exclusão autenticada de forma reforçada.

## What Changes

- Evoluir `DELETE /api/v1/privacy/account` para aceitar `password` **ou** `reauthToken` (prova OAuth de uso único, validade curta, vinculada ao titular e à sessão atual).
- Adicionar a finalidade `REAUTH` ao fluxo OAuth de Google e GitHub, na Web e no handoff mobile, com `state` anti-CSRF, uso único, expiração curta e rate limit.
- Contas com senha (`hasPassword == true`) continuam reautenticando por senha. Contas só sociais (`hasPassword == false`) reautenticam pelo provedor já vinculado, sem cadastrar senha.
- Expor o fluxo em `/configuracoes` (Web) e na tela **Mais** (Android), com aviso de irreversibilidade, digitação de `EXCLUIR`, limpeza de sessão após `204` e retorno à tela deslogada.

### Fora de escopo

- Desktop (Tauri), MCP e revisão da página `/privacidade`.
- Backups (issue #180).
- Exigir TOTP/MFA na exclusão.
- Cadastro obrigatório de senha para contas sociais.
- iOS validado neste ambiente.

## Capabilities

### New Capabilities

- Nenhuma capacidade nova de módulo; o comportamento entra nas specs existentes de privacidade, identidade e UI.

### Modified Capabilities

- `privacy/account-erasure`: exclusão com senha ou `reauthToken`; contas sociais sem senha.
- `identity/oauth-mobile-handoff`: handoff de reautenticação devolve `reauthToken` em vez de nova sessão.
- `ui-web/account-deletion`: fluxo em `/configuracoes`.
- `ui-mobile/account-deletion`: fluxo na tela Mais.

## Impact

- **API**: corpo tipado de `DELETE /api/v1/privacy/account`; `POST /api/v1/auth/oauth/{provider}/reauth-url`; callback OAuth com finalidade `REAUTH`; `POST /api/v1/auth/oauth/mobile-reauth-handoff`.
- **Banco**: migration Flyway para finalidade/sessão em `oauth_authorization_state` e `oauth_mobile_handoff`, e tabela `oauth_reauth_proof`.
- **Módulos**: `privacy` continua falando com `identity` só por `AccountClosureService` (`@NamedInterface`).
- **ADRs**: ADR-0003, ADR-0020 (step-up estava fora de escopo), ADR-0023, ADR-0030, ADR-0037. Novo ADR-0052 para reautenticação OAuth na exclusão.
- **Issue**: [GitHub #179](https://github.com/Arthur-MARKOWICZ/Controle_de_Gastos/issues/179).
