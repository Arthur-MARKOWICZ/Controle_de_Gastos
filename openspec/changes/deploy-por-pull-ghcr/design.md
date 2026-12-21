## Context

Hoje o job `deploy` de `.github/workflows/deploy.yml` constrói `controle-gastos-backend:latest` e `controle-gastos-web:latest`, envia o `compose.yaml` como `compose.yaml.next`, carrega as imagens por SSH e executa um script remoto (stdin do SSH) que exporta os segredos, sobe o PostgreSQL, aplica `ALTER ROLE` e recria `backend web`, esperando `http://127.0.0.1:8083/actuator/health/readiness` e `http://127.0.0.1:3000/`. Não há `runtime.env`, versão registrada nem rollback. Ver `proposal.md` e o contrato da change `deploy-por-pull-ghcr` do Rotina (nomes de imagem, pacote, hook, estado em `BASE_DIR`).

## Goals / Non-Goals

**Goals:** publicar imagens e pacote versionados sem mexer no deploy por SSH; dar ao Gastos versão e rollback; mover para o pacote o que o script remoto faz de específico do Gastos; permitir gravar o env na VPS sob demanda.

**Non-Goals:** o puxador (`vps-infra`); desligar o SSH do deploy; nginx/HTTPS; mudar código de aplicação.

## Decisions

1. **Compose com `${APP_VERSION:-latest}`.** O deploy atual não define `APP_VERSION`, então resolve `latest` e nada muda. O puxador define `APP_VERSION=<sha12>` (contrato). Alternativa descartada: trocar `latest` por sha já no deploy por SSH (exigiria enviar e carregar tags novas e quebraria o rollback implícito para `latest`).
2. **Build marca `latest` e `sha12`; publicação depois do deploy por SSH.** Um único build alimenta os dois caminhos. Publicar depois do SSH evita que uma falha do GHCR bloqueie o deploy em produção durante a convivência. `docker image save` continua enviando só `latest`.
3. **Só na `main` e permissão mínima.** Os passos de publicação têm `if: github.ref == 'refs/heads/main'` (o workflow também aceita `workflow_dispatch` em outras branches). `packages: write` fica no job `deploy`, não no workflow. Login com `GITHUB_TOKEN` por `docker login --password-stdin`, sem action nova. As imagens levam o label `org.opencontainers.image.source` para o pacote se vincular ao repositório e aceitar pushes seguintes com o `GITHUB_TOKEN`.
4. **Ordem de push:** tags `<sha12>` das imagens; `IMAGENS.lock` (digests publicados); pacote `<sha12>`; `:main` das imagens; `:main` do pacote por último, porque é a tag que o puxador consulta. Tudo em `infra/deploy/publicar-ghcr.sh` (testável com docker/git simulados): retry 3x em login/push, `:<sha12>` existente nunca sobrescrito, `:main` (via `buildx imagetools create`) só se `GITHUB_SHA` é o topo de `origin/main`, `inspect` trata `manifest unknown|name unknown|not found|no such manifest` como inexistente e aborta em `denied|unauthorized|forbidden|timeout|connection` (confirmar no primeiro run real), `ls-remote` com 3 tentativas (falha da consulta => script falha; "não é o topo" => só `:<sha12>` + aviso), `::add-mask::`, `docker logout` em trap, `timeout-minutes: 10`, passo `continue-on-error` com `::warning::`.
5. **Pacote montado por `infra/deploy/montar-pacote.sh`** (testável): valida o compose com `config --quiet` (também em `--validar`, antes de qualquer push), copia os scripts e o compose e escreve `VERSION`, `VERSION_FULL` e `IMAGENS.lock` (validado por regex). `infra/deploy/Dockerfile` é `FROM scratch` + `COPY . /` + `CMD ["/VERSION"]` (o `CMD` só permite `docker create` em imagem vazia).
6. **`runtime.env` com tudo que o compose precisa, exceto `APP_VERSION`.** O Rotina deixa constantes de produção nos scripts; no Gastos elas são muitas (binds, cookie, origens) e o `compose` depende delas, então o `sincronizar-env.sh` as grava no arquivo (`COMPOSE_DISABLE_ENV_FILE`, `*_BIND_ADDRESS`, `AUTH_COOKIE_*`, `AUTH_ALLOWED_ORIGINS`, `NEXT_PUBLIC_API_URL`, `AUTH_PASSWORD_RESET_MAIL_ENABLED`). Quem carrega o arquivo (puxador, `rollback.sh`) só precisa exportar `APP_VERSION`. Constantes de produção: arquivo único `infra/deploy/constantes-producao.env` (só `NOME=valor`; leitores ignoram comentários/brancos com `grep -Ev '^(#|$)'`), lido por `deploy.yml` e `sincronizar-env.sh`. O SSH usa `ConnectTimeout=15`, `ConnectionAttempts=3`, `ServerAliveInterval/CountMax` e repete só no exit 255; a escrita remota é `umask 077` + `rm -f .new` + trap de limpeza + conferência da sentinela `# fim` (`tail -n1`) + `chmod 0600` + `mv -f`. Hook, `rollback.sh` (e o puxador) recusam arquivo sem sentinela ou com obrigatórias vazias.
7. **`deploy-hook.sh pre-up <sha12>`** faz o que o script remoto faz antes do `up backend web`: confere imagens locais, valida o compose, `up --wait postgres` e `ALTER ROLE` por `\getenv` (a senha nunca vai em argumento nem stdin). Nada de nginx.
8. **Nginx/HTTPS fora do hook:** `infra/nginx/install-https.sh` é manual, global da VPS e independente da versão da aplicação (ADR-0012); não entra no pacote.
9. **Rollback:** scripts do Rotina adaptados (`backend`/`web`, portas 8083/3000, projeto `controle-gastos`). Com containers em `latest`/tag ilegível, sem SHA explícito recusa (o `.current` não reflete o que roda).
10. **Convivência:** o deploy por SSH cria `/srv/controle-gastos/.deploy-ssh-ativo` e exporta `APP_VERSION=latest`; o puxador recusa agir com o marcador presente. O job `deploy` e o passo de publicação só rodam na `main`; `sincronizar-env.yml` também, com `environment: production` (criar e restringir à `main` no GitHub).

## Risks / Trade-offs

- [Persistir segredos na VPS contradiz o ADR-0012] → ADR-0041 aceito em 2026-12-21 por decisão explícita do usuário, com os riscos registrados (persistência e backups, chaves TOTP/VAPID, rotação e deriva, pacotes privados com token de leitura) e a evolução futura (cosign/attestation).
- [Pacote GHCR novo não vinculado ao repositório] → label `source`; se o primeiro push falhar por permissão, ajustar "Manage Actions access" do pacote.
- [Falha de publicação depois de um deploy bem-sucedido] → passo `continue-on-error` com aviso explícito e retry; `:main` só avança quando tudo foi enviado e o commit é o topo da main.
- [Migrations Flyway não são revertidas pelo rollback] → o aviso do `rollback.sh` permanece.
- [`runtime.env` ausente na primeira ativação] → o `rollback.sh` recusa com mensagem clara; o puxador exige o arquivo (contrato).

## Migration Plan

1. Mergear este change (convivência): o deploy por SSH segue; o GHCR passa a receber imagens e pacote.
2. Aceitar o ADR-0041, rodar `sincronizar-env` uma vez e conferir o `runtime.env` na VPS (0600).
3. Configurar o Gastos no puxador em `observar`, depois `agir` (em `vps-infra`).
4. Remover os passos de SSH do `deploy.yml` e, por fim, os secrets `DEPLOY_*` não usados pelo `sincronizar-env`.

**Reversão:** nada do deploy atual foi removido; basta ignorar a publicação.

## Open Questions

- O puxador usa token fino com `Deployments: write` e `Contents: read` (checagem de downgrade em `agir`); `REPO_GITHUB` do Gastos = `Arthur-MARKOWICZ/Controle_de_Gastos`; VPS precisa de `docker compose` v2 e `python3`.
- O puxador do Rotina pode exigir o `deploy-hook.sh` com outra assinatura do que `pre-up <sha12>`; seguimos o contrato.
- Visibilidade dos pacotes (privados, leitura com token) a confirmar na criação.
