# Tasks

## 1. Pacote e scripts (TDD)

- [x] 1.1 Escrever `infra/deploy/test.sh` (registrar-versao, rollback, hook, montar-pacote, sincronizar-env; ≥ 7 cenários por unidade) e verificar que falha antes dos scripts
- [x] 1.2 Implementar `registrar-versao.sh`, `rollback.sh`, `deploy-hook.sh`, `montar-pacote.sh`, `sincronizar-env.sh` e `Dockerfile` do pacote; verificar `bash infra/deploy/test.sh` verde
- [x] 1.3 Verificar que o pacote é extraível com `docker create` + `docker cp`

## 2. Compose e workflows

- [x] 2.1 Estender `infra/test-production-config.sh` (compose por `APP_VERSION`, publicação só na `main`, permissões mínimas, `sincronizar-env`) e verificar a falha inicial
- [x] 2.2 `compose.yaml` com `${APP_VERSION:-latest}`; `deploy.yml` marca `sha12` e publica no GHCR após o deploy por SSH; novo `sincronizar-env.yml`; verificar `sh infra/test-production-config.sh` verde

## 3. Documentação

- [x] 3.1 ADR-0041 (deploy por pull no GHCR)
- [x] 3.2 ADR-0041 aceito (2026-12-21, decisão do usuário): nota de revisão em ADR-0010/ADR-0012, `docs/privacy/operacao-da-borda-https.md`, `docs/deploy/https-producao.md` e `docs/deploy/teste-entrega-conteineres.md`

## 3b. Achados de revisão (contrato v2)

- [x] 3b.1 `publicar-ghcr.sh` (retry, `:sha12` imutável, `:main` só no topo da main, `inspect` distingue "not found", `IMAGENS.lock` após o push) + passo `continue-on-error` com aviso
- [x] 3b.2 `montar-pacote.sh` com `VERSION_FULL` e `IMAGENS.lock` validados e modo `--validar`
- [x] 3b.3 `sincronizar-env.sh`: sentinela `# fim`, `.new` limpo, 0600, `ServerAlive*`, retry só no 255; hook e `rollback.sh` recusam env incompleto
- [x] 3b.4 `sincronizar-env.yml` só na `main` com `environment: production`; job `deploy` só na `main`
- [x] 3b.5 `rollback.sh` recusa com containers em `latest`; marcador `.deploy-ssh-ativo` e `APP_VERSION=latest` no deploy por SSH
- [x] 3b.6 Constantes de produção em `infra/deploy/constantes-producao.env`; dono do GHCR derivado
- [x] 3b.7 Testes: `infra/deploy/test.sh` (ssh simulado executa a string remota; retenção com `image ls` por repositório e imagens `ghcr.io`/outros projetos; publicação) e `infra/test-production-config.sh` (`if` amarrado ao passo e ordem sha12 → main → pacote)

## 3c. Última rodada de revisão

- [x] 3c.1 `publicar-ghcr.sh`: falha de `ls-remote` (3 tentativas) falha o script sem mover `:main`; "não é o topo" só publica `:<sha12>`; textos de "não existe" ampliados; `::add-mask::`; `docker logout` em trap; testes de ambos os grupos
- [x] 3c.2 `timeout-minutes: 10` no passo; `grep -Ev '^(#|$)'` nas constantes; testes estáticos (formato de `constantes-producao.env`, publicação depois do SSH)
- [x] 3c.3 ADR-0041 e `docs/deploy`: token `Deployments: write` + `Contents: read`, `REPO_GITHUB`, `docker compose` v2 e `python3`

## 3d. Primeiro deploy real (run 50902950737)

- [x] 3d.1 Publicação no GHCR independe do SSH: `id: construir` no build e `if: ${{ !cancelled() && main && steps.construir.outcome == 'success' }}`; testes estáticos em `infra/test-production-config.sh`
- [x] 3d.2 SSH tolerante a timeout no deploy por SSH (`ConnectTimeout`, `ConnectionAttempts`, `ServerAlive*` em todo `SSH`/`SCP`; 5 tentativas na primeira conexão)

## 4. Fases seguintes (fora deste PR)

- [ ] 4.0 Criar o environment `production` no GitHub restrito à `main`
- [ ] 4.1 Primeira execução real de `sincronizar-env` e do push ao GHCR (confirmar os textos do `imagetools inspect` para tag inexistente); conferir `:main` e a extração do pacote
- [ ] 4.2 Configuração do Gastos no puxador (`vps-infra`): `observar`, depois `agir`
- [ ] 4.3 Remover SSH do `deploy.yml` e os secrets `DEPLOY_*` não usados; `/openspec-verify-change`
