# Design

## Context

Ver proposal.md. Restrições observadas no código:

- `compose.yaml` sobe PostgreSQL, backend e web com padrões de teste (cookie sem `Secure`, origem `http://localhost:3000`); declara a rede externa `monitoring`. Só o PostgreSQL tem healthcheck.
- Cadastro é limitado a 5 tentativas por IP a cada 15 minutos (`AuthAttemptService`, tabela `auth_attempt`).
- Convite só aceita conta com e-mail verificado (`UserDirectory.findVerifiedByEmail`). A verificação só é gravada pela redefinição de senha (`changePasswordAndVerifyEmail`); nem o login social a grava.
- O envio de e-mail e o token de redefinição (`PasswordResetService`, hash SHA-256, envio após o commit) já existem.
- `GoogleOAuthClient` não lê `email_verified`. O GitHub só expõe como público um e-mail já verificado.

## Goals / Non-Goals

**Goals:** mesmo comando local e no CI; código de produção muda só para a verificação de e-mail.

**Non-Goals:** paralelizar a suíte; page objects ou framework de fixtures próprio.

## Decisions

1. **Playwright dentro de `web/` (`web/e2e/`)**, com o `pnpm` e o lockfile que já existem. Alternativa: pacote E2E na raiz — mais um workspace e lockfile sem ganho.
2. **Stack pelo `compose.yaml` existente**, projeto separado (`-p controle-gastos-e2e`) e `--env-file /dev/null`, para valerem os padrões de teste e não o `.env` do desenvolvedor. Cria a rede `monitoring` se faltar, espera `http://127.0.0.1:8083/actuator/health/readiness` (como o deploy; o `health` agregado responde 503 sem SMTP configurado) e a web, e derruba com `down -v`. Testa as imagens que vão para produção. Alternativa: `bootRun` + `next dev` — mais rápido, mas diverge do deploy.
3. **Preparo de banco via `docker compose exec postgres psql`**, sem cliente PostgreSQL novo:
   - marcar `email_verified_at` do convidado (decisão do mantenedor; mesma técnica dos testes de integração). Alternativa recusada: redefinição real de senha com SMTP falso.
   - limpar `auth_attempt` antes de cada cadastro, para o limite por IP não derrubar a suíte. Alternativa: variar `X-Forwarded-For` por contexto — depende de proxy e de CORS.
4. **`workers: 1`**: o preparo acima é global e a suíte é pequena. Projetos `desktop` (Desktop Chrome) e `mobile` (Pixel 7), ambos Chromium.
5. **Cada teste cria suas contas** com e-mail único; nada depende da ordem. Seletores por papel/rótulo acessível; sem `data-testid` salvo quando não houver alternativa. Sem esperas fixas.
6. **Evidência:** `trace: retain-on-failure`, `screenshot: only-on-failure`, relatório HTML; no CI, upload desses diretórios mais `docker compose logs`, 7 dias. `retries: 1` no CI, para o relatório marcar instabilidade sem escondê-la.
7. **Gate:** job `e2e` incluído em `needs` de `pr-validado`, com actions fixadas por SHA como nas demais.
8. **ADR-0030** ganha uma seção sobre a camada E2E (não conta para cobertura; a regra de 7 testes por unidade não se aplica a jornadas). Não precisa de ADR novo: não há módulo nem contrato público novo.

9. **Verificação de e-mail no `identity`, copiando a redefinição de senha:** tabela própria de tokens (hash, 24 h), envio após o commit, token no fragmento da URL, mesmo interruptor `mail-enabled` e mesma exigência de https. O remetente existente ganha um método; sem interface nova. Alternativa: reusar a tabela de reset com uma coluna de finalidade — um erro ali permitiria trocar senha com link de confirmação.
10. **Endpoints:** `POST /api/v1/auth/email-verification` (reenvio) e `POST /api/v1/auth/email-verification/confirm`, ambos autenticados. Exigir sessão no confirm impede que alguém cadastre o e-mail de outra pessoa e seja verificado pelo clique dela. ADR-0053 registra.
11. **Web:** rota `/verificar-email` que guarda o token em `sessionStorage` até o login; o aviso fica na tela de segurança e usa o `emailVerified` que a API já devolve.
12. **Migração:** cria a tabela e marca `email_verified_at` de contas sem senha cujo `provider_email` é igual ao e-mail da conta. Exclusão de conta e retenção tratam os tokens como os de reset.

## Risks / Trade-offs

- [Suíte instável bloqueia merges] → poucas jornadas, sem esperas fixas, `retries: 1`; três execuções locais seguidas verdes antes de entrar no gate.
- [Build das imagens alonga o PR] → job paralelo aos demais, `timeout-minutes: 30`.
- [SQL direto acopla a suíte ao esquema] → restrito a um único arquivo auxiliar.
- [A suíte E2E não recebe e-mail] → o envio fica desligado nela e o convidado é verificado por SQL; a confirmação é coberta por testes de integração do backend (remetente falso) e da Web.
- [Envio desligado ou SMTP fora em produção] → cadastro e login seguem funcionando; reenvio depois.
- [Cadastro dispara e-mail para endereço alheio] → limite de 5 cadastros por IP a cada 15 minutos; o clique sozinho não verifica nada.
- [Conta social não verificada antes da migração com e-mail diferente] → usa o reenvio.
- [`main` com duas migrações `V49`] → corrigir antes (há uma branch `fix/migracao-v49-duplicada` local); a migração desta mudança usa o próximo número livre.

## Migration Plan

Migração aditiva; rollback mantém a tabela sem uso. Confirmar em produção `mail-enabled` e a URL pública.
- [Portas 3000/8080 ocupadas pela stack de desenvolvimento] → `make e2e` falha; documentar no README.
