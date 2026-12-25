# Proposal

## Why

Nenhum teste valida a integração real entre Web, autenticação, API e PostgreSQL (issue #184, P1 pré-beta). Uma regressão nos fluxos críticos só aparece para o usuário.

Ao planejar o fluxo de compartilhamento apareceu uma falha: o convite exige e-mail verificado, mas só a redefinição de senha grava a verificação. Quem acabou de se cadastrar (com senha ou Google/GitHub) não pode ser convidado.

## What Changes

- **Confirmação de e-mail:** o cadastro por senha envia um link; a conta pode reenviá-lo em Segurança; a confirmação exige sessão da própria conta. O login continua liberado sem confirmar.
- Cadastro por Google/GitHub já entra verificado quando o provedor confirma o e-mail; contas sociais existentes são marcadas por migração.
- Suíte Playwright em `web/e2e/` que roda contra a stack real (`compose.yaml`: PostgreSQL, backend e web).
- Cinco fluxos: cadastro/login; renda + verba; gasto + saldo/ritmo; compartilhamento/acerto entre duas contas; exclusão de conta.
- Dois perfis no Chromium: desktop e celular (viewport móvel).
- Novo job `e2e` em `.github/workflows/pull-request.yml`, exigido por `pr-validado` (**bloqueia o merge**).
- Falha publica relatório, traces e screenshots como artefato do CI.
- Alvo `make e2e` para rodar localmente o mesmo que o CI.

**Fora do escopo:** importação de extrato; Firefox e WebKit; Android, desktop Tauri e MCP; OAuth social, MFA e e-mail real na suíte E2E; exigir confirmação para login; telas de confirmação nativas no Android e desktop; testes visuais, de carga ou contra produção; mudar a regra do convite.

## Capabilities

### New Capabilities

- `quality/e2e-web`: o que a verificação ponta a ponta da Web cobre, quando roda, quando reprova e o que publica em caso de falha.
- `identity/email-verification`: como uma conta comprova a posse do e-mail.
- `ui-web/email-verification`: confirmação e reenvio na Web.

### Modified Capabilities

Nenhuma. `quality/ci-verification` trata das verificações por módulo e não muda.

## Impact

- `web/`: nova devDependency `@playwright/test`, `web/e2e/`, exclusões no Vitest.
- CI (mais um job bloqueante), `Makefile`, `README.md`.
- ADR-0030 (padrão de testes) ganha a camada E2E. 
- Backend (`identity`): dois endpoints novos, migração Flyway, envio de e-mail; Google passa a ler `email_verified`.
- Contrato OpenAPI e tipos gerados do MCP; Web.
- ADR-0055 novo (contrato público de verificação); restringem: ADR-0005, ADR-0018 (e-mail), ADR-0020 (login social).
- Em produção o envio depende de `AUTH_PASSWORD_RESET_MAIL_ENABLED=true` e `AUTH_PUBLIC_APP_URL` em https.
- **Pré-requisito:** a `main` tem duas migrações `V49`, o que impede o backend de subir; precisa estar corrigido antes da suíte.
- Dependência da issue (exclusão de conta na UI) já está na `main`.
