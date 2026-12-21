## Why

O deploy do Controle de Gastos constrói as imagens no runner e as empurra para a VPS por SSH (`docker image save | ssh docker load`). A conexão de entrada do runner para a VPS perde pacotes de forma intermitente: o Gastos teve 4 falhas `ssh: connect … Connection timed out` em 11 dias e o Rotina, 6 em um dia, com a VPS ociosa. Reforçar o SSH não resolveu. A saída, decidida na change `deploy-por-pull-ghcr` do Controle de Rotina, é a VPS buscar a imagem pronta no GHCR (conexão de saída, que funciona). Este change cobre o lado do repositório do Gastos; o puxador na VPS vive em `vps-infra`.

## What Changes

- **Fase de convivência:** o deploy por SSH atual continua como está. O change só acrescenta a publicação no GHCR depois dele.
- **Versionamento por commit:** o `compose.yaml` passa a usar `${APP_VERSION:-latest}` nas imagens `backend` e `web`; o build marca `latest` e o `sha12`. Sem `APP_VERSION`, tudo se comporta como hoje.
- **Publicação no GHCR (só na `main`):** `ghcr.io/<dono>/controle-gastos-{backend,web}:<sha12>` e `:main`, mais o pacote de deploy `controle-gastos-deploy:<sha12>`/`:main` (`FROM scratch` com `compose.yaml`, `VERSION`, `VERSION_FULL`, `IMAGENS.lock`, `registrar-versao.sh`, `rollback.sh` e `deploy-hook.sh`). O compose é validado (`config --quiet`) antes de publicar.
- **Gastos ganha versão e rollback:** `registrar-versao.sh` (`.current`/`.previous`, retenção das 3 últimas imagens) e `rollback.sh`, adaptados do Rotina.
- **`deploy-hook.sh`:** leva para o pacote o ajuste de senha do role do PostgreSQL que hoje está no script remoto do `deploy.yml`.
- **Env na VPS:** workflow manual `sincronizar-env.yml` grava `/srv/controle-gastos/runtime.env` (0600, atômico) a partir dos secrets, com as validações atuais e SSH com `ConnectTimeout`/`ConnectionAttempts` e repetição. **Hoje o Gastos não persiste segredos na VPS** (ADR-0012); isto muda e é coberto pelo ADR-0041, aceito em 2026-12-21.

## Capabilities

### New Capabilities
- `deploy-publicacao-ghcr`: o CI publica imagens versionadas e o pacote de deploy no GHCR, só na `main`, sem alterar o deploy por SSH.
- `deploy-env-producao`: o `runtime.env` de produção vive na VPS e é sincronizado sob demanda.
- `deploy-versao-rollback`: o Gastos registra a versão implantada, retém as 3 últimas imagens e volta para a anterior.

### Modified Capabilities
Nenhuma (não existem specs de deploy vigentes no Gastos).

## Impact

- **Arquivos:** `compose.yaml`, `.github/workflows/deploy.yml`, novo `.github/workflows/sincronizar-env.yml`, `infra/deploy/` (scripts, `Dockerfile` do pacote, `test.sh`), `infra/test-production-config.sh`, ADR-0041.
- **ADRs:** novo ADR-0041 (aceito); **revisa parcialmente** o ADR-0010 (sem registry externo, `latest`) e o ADR-0012 (cláusula "não persiste um arquivo de segredos na VPS"), além de `docs/privacy/operacao-da-borda-https.md` e `docs/deploy/https-producao.md` quando o ADR for aceito.
- **GitHub:** pacotes no GHCR; `packages: write` só no job que publica.
- **vps-infra / VPS:** configuração do Gastos no puxador, credencial de leitura do GHCR e criação do `runtime.env` (fora deste change).
- **Fora do escopo:** o puxador, a ativação do modo `agir`, a remoção do SSH do `deploy.yml` e dos secrets `DEPLOY_*` (fases posteriores); nginx/HTTPS (`infra/nginx/install-https.sh`, manual e fora do ciclo de versão); código de aplicação (backend, web, mobile, desktop, MCP).
