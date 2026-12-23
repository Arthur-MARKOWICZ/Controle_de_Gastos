# ADR-0041: Deploy por pull de imagens do GHCR

## Status

Aceito, por decisão explícita do usuário em 2026-12-21. Revisa parcialmente o
[ADR-010](0010-teste-de-entrega-de-conteineres.md) (sem registry externo; tag
`latest`; transferência por SSH) e a cláusula do
[ADR-012](0012-nginx-central-e-https-por-subdominio.md) que proíbe persistir um
arquivo de segredos na VPS. As demais cláusulas de ambos seguem em vigor.

## Data

2026-12-21

**2026-12-23:** fim da convivência, por decisão do usuário. O `deploy.yml` não usa
mais SSH: publicar no GHCR é o deploy, e falha na publicação reprova o job. SSH
fica só no `sincronizar-env.yml`. As cláusulas de convivência abaixo são histórico.
Exige o puxador do Gastos em `MODO=agir`.

## Contexto

O deploy constrói as imagens no runner e as envia para a VPS por
`docker image save | ssh docker load`, mantendo uma conexão SSH longa e vários
comandos de entrada. Essa conexão perde pacotes de forma intermitente: houve 4
falhas `Connection timed out` em 11 dias neste repositório (e 6 em um dia no
Controle de Rotina), com a VPS ociosa e respondendo a cada tentativa. Reforçar o
SSH não resolveu; o problema está no caminho runner → VPS. Conexões de saída da
VPS funcionam e já baixam imagens do GHCR para outros projetos. Além disso, o
Gastos usa só `latest`: não há versão registrada nem rollback.

## Decisão

- **Registro:** publicar as imagens no GHCR como
  `ghcr.io/<dono>/controle-gastos-{backend,web}:<sha12>` e `:main` (dono derivado
  de `GITHUB_REPOSITORY_OWNER` em minúsculas), só na `main`, depois da validação e
  do deploy por SSH. A publicação (`infra/deploy/publicar-ghcr.sh`) tem retry de 3
  tentativas em login e push, falha como aviso (o passo usa `continue-on-error`),
  nunca sobrescreve um `:<sha12>` já publicado com outro digest e só move `:main`
  quando o commit ainda é o topo de `origin/main`. O compose usa `${APP_VERSION:-latest}`, então o
  deploy por SSH atual segue válido durante a convivência.
- **Pacote de deploy:** imagem `controle-gastos-deploy:<sha12>`/`:main`
  (`FROM scratch`) com `compose.yaml`, `VERSION` (sha12), `VERSION_FULL` (SHA de 40
  hex), `IMAGENS.lock` (`<serviço>=<repo>@sha256:<digest>`, gerado depois do push
  das imagens), `registrar-versao.sh`, `rollback.sh` e `deploy-hook.sh`; o
  puxador copia só essa lista. Compose e imagens são sempre da mesma versão. O
  compose é validado com `config --quiet` antes de qualquer push.
- **Puxador na VPS** (em `vps-infra`, fora deste repositório): consulta a tag
  `main` do pacote, baixa, executa `deploy-hook.sh pre-up <sha12>`, atualiza
  `backend web`, confere a saúde e registra a versão, com rollback automático.
- **Hook:** o ajuste de senha do role do PostgreSQL (hoje no script remoto do
  `deploy.yml`) passa a viver em `deploy-hook.sh`. O nginx/HTTPS **não** entra: é
  infraestrutura global da VPS, instalada manualmente por
  `infra/nginx/install-https.sh` (ADR-012) e independente da versão da aplicação.
- **Versão e rollback:** `.current`/`.previous`, retenção das 3 últimas imagens
  por serviço e `rollback.sh`, como no Controle de Rotina.
- **Env de produção na VPS:** `/srv/controle-gastos/runtime.env` (0600, escrita
  atômica) é gravado pelo workflow manual `sincronizar-env.yml` (só na `main`,
  `environment: production`) a partir dos GitHub Secrets, com as validações do
  deploy atual e SSH com `ConnectTimeout`, `ServerAliveInterval`,
  `ConnectionAttempts` e repetição só no exit 255. A última linha do arquivo é a
  sentinela `# fim`, conferida no remoto antes do `mv`; hook, `rollback.sh` e
  puxador recusam um arquivo sem a sentinela ou com variável obrigatória vazia
  (senão o Compose cairia nos defaults públicos de teste). As constantes de
  produção vivem em `infra/deploy/constantes-producao.env`, lido pelo
  `deploy.yml` e pelo `sincronizar-env`. O Compose continua com
  `COMPOSE_DISABLE_ENV_FILE=1` (não lê `.env`).
- **Convivência:** o deploy por SSH cria `/srv/controle-gastos/.deploy-ssh-ativo`
  e fixa `APP_VERSION=latest`; o puxador recusa agir enquanto o marcador existir.
  Com containers em `latest`, `rollback.sh` sem argumento recusa (o `.current`
  não diz o que roda); com `rollback.sh <sha>` funciona.
- **Puxador (VPS):** usa um token fino do GitHub com `Deployments: write` **e**
  `Contents: read`. `Contents: read` é obrigatório para a checagem de downgrade em
  `agir` (comparar o commit candidato com o da `main`). O `REPO_GITHUB` do Gastos
  no `.conf` do `vps-infra` será `Arthur-MARKOWICZ/Controle_de_Gastos` (nome real
  do repositório; o dono do GHCR continua derivado em minúsculas). A VPS precisa
  de `docker compose` v2 e `python3`.
- **Publicação:** `publicar-ghcr.sh` distingue consulta que falha (3 tentativas;
  o script falha e `:main` não se move; o passo é `continue-on-error` na
  convivência) de "não é o topo da main" (só `:<sha12>`, aviso, exit 0). No
  `imagetools inspect`, `manifest unknown`, `name unknown`, `not found` e
  `no such manifest` (qualquer caixa) significam "não existe"; `denied`,
  `unauthorized`, `forbidden`, `timeout` e `connection` abortam. Esses textos
  devem ser confirmados no primeiro run real.
- **Fases:** convivência (este change: só acrescenta publicação e scripts) →
  puxador em `observar` → `agir` → remoção do SSH do `deploy.yml` e dos secrets
  `DEPLOY_*` que o `sincronizar-env` não usa.

## Alternativas consideradas

### Reforçar o SSH (retries, outra porta)

Já tentado sem sucesso; a perda é no caminho de rede e não na configuração.

### Registry próprio na VPS

Mais uma peça para operar e proteger; o GHCR já é usado por outros projetos da VPS.

### Compose mantido em `vps-infra` ou repositório clonado na VPS

Acopla mudanças da aplicação às da infraestrutura ou exige chave de deploy e
`git` na VPS. O pacote de deploy leva o compose junto da imagem.

### Manter segredos só no stdin do SSH

É o estado atual do ADR-012, mas obriga o deploy a abrir uma conexão de entrada
para cada versão, que é exatamente o que falha. O puxador precisa do ambiente sem
o GitHub.

## Consequências

- O deploy deixa de ser síncrono com o merge (até ~1–2 min depois) e o resultado
  passa a ser visto em Deployments/Alertmanager (a cargo do puxador).
- **Segredos passam a existir em disco na VPS** (`runtime.env`, 0600, usuário
  `deploy`). O arquivo nunca vai ao Git, a logs ou a imagens, e o
  `sincronizar-env` não imprime valores. Riscos aceitos e mitigações:
  - **Persistência:** o arquivo sobrevive à recriação dos containers e entra em
    backups e snapshots da VPS (inclusive os do provedor). Backups da VPS passam a
    ser dados sensíveis: cifrar e restringir.
  - **Conteúdo:** além de senhas e do `AUTH_JWT_SECRET`, o arquivo contém chaves
    que protegem dados em repouso: `AUTH_TOTP_ENCRYPTION_KEY` (cifra os segredos
    TOTP do MFA) e a chave privada VAPID (Web Push). Quem lê o arquivo lê essas
    chaves.
  - **Quem lê:** o usuário `deploy`, `root` e quem tiver acesso ao socket Docker.
    O Docker já guarda as mesmas variáveis no metadado dos containers, então o
    grupo de acesso não cresce, mas a superfície de backup e cópia sim.
  - **Rotação e deriva:** a fonte de verdade são os GitHub Secrets. Enquanto o
    `sincronizar-env` não rodar, a VPS mantém o valor antigo (deriva): rotacionar um
    segredo exige alterar o Secret **e** rodar o workflow, e depois recriar os
    containers (deploy ou `rollback.sh`). Rotacionar `AUTH_TOTP_ENCRYPTION_KEY`
    exige migração dos segredos já cifrados.
  - **Integridade:** a sentinela `# fim` e a recusa de variáveis vazias evitam que
    um stream truncado vire o arquivo de produção com defaults de teste.
  - **Pacotes no GHCR:** privados, lidos pela VPS com token somente-leitura
    (`read:packages`), que fica na VPS e é rotacionável. O
    `GITHUB_TOKEN` do workflow só tem `packages: write` no job que publica.
  - **Workflows sensíveis:** `deploy.yml` (SSH e publicação) e `sincronizar-env.yml`
    só rodam na `main`; este último usa `environment: production`, que precisa ser
    criado no GitHub (Settings > Environments) com "Deployment branches" restrito à
    `main`. Sem isso o `if` é a única barreira.
  Se aceito, atualizar `docs/privacy/operacao-da-borda-https.md` e
  `docs/deploy/https-producao.md` (feito neste PR).
- Imagens passam a ter tags por commit; `latest` continua só para o deploy por
  SSH e some quando ele for removido.
- Migrations Flyway não são revertidas pelo rollback; a versão alvo precisa ser
  compatível com o schema atual.
- O primeiro push cria os pacotes no GHCR; o label
  `org.opencontainers.image.source` os vincula ao repositório para que o
  `GITHUB_TOKEN` continue podendo publicar. A VPS precisa de credencial
  somente-leitura (`read:packages`).
- **Retenção:** `registrar-versao.sh` só enxerga o repositório local
  `controle-gastos-*`; a tag `ghcr.io/...` que o puxador baixou é removida por ele
  mesmo depois do retag para o nome local (comportamento do puxador, em `vps-infra`).
- **Evolução futura:** assinar as imagens e o pacote (cosign) e publicar
  attestations de proveniência; hoje a integridade vem do `IMAGENS.lock` por digest
  e do GHCR privado, sem verificação de assinatura.

## Fontes

- [GitHub — publicar imagens Docker no GHCR](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry)
- [Docker — `docker create` e `docker cp`](https://docs.docker.com/reference/cli/docker/container/cp/)
- Change `deploy-por-pull-ghcr` (Controle de Rotina) e `openspec/changes/deploy-por-pull-ghcr/`
