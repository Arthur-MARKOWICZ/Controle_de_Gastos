## ADDED Requirements

### Requirement: Imagens versionadas no GHCR
Depois de a validação passar na `main`, o workflow de deploy MUST publicar `ghcr.io/<dono>/controle-gastos-backend` e `ghcr.io/<dono>/controle-gastos-web` (dono = `GITHUB_REPOSITORY_OWNER` em minúsculas) com a tag do SHA de 12 caracteres do commit e atualizar a tag móvel `main` para o mesmo conteúdo. O workflow MUST NOT publicar nem fazer SSH fora da `main`. Login e push MUST ter 3 tentativas. O passo MUST usar `continue-on-error: true` e emitir `::warning::` explícito ("produção atualizada pelo SSH; publicação no GHCR falhou") quando falhar. Um `:<sha12>` já publicado MUST NOT ser sobrescrito com outro digest, e `:main` MUST avançar somente quando o commit é o topo atual de `origin/main`. A consulta `imagetools inspect` MUST tratar `manifest unknown|name unknown|not found|no such manifest` (qualquer caixa) como "não existe" e abortar em `denied|unauthorized|forbidden|timeout|connection` e qualquer outro erro (textos a confirmar no primeiro run real). A consulta `git ls-remote` do topo da `main` MUST ter 3 tentativas; se falhar, o script MUST falhar com mensagem clara sem mover `:main`; se o commit não for o topo, MUST publicar só `:<sha12>` com `::warning::` e exit 0. O script MUST mascarar o header básico (`::add-mask::`) e executar `docker logout` ao sair; o passo MUST ter `timeout-minutes: 10` e vir depois do deploy por SSH.

#### Scenario: Merge na main com testes verdes
- **WHEN** o commit `abc123def456…` entra na `main` e a validação passa
- **THEN** backend e web existem no GHCR como `:abc123def456` e `:main`

#### Scenario: Execução fora da main
- **WHEN** o workflow roda por `workflow_dispatch` em outra branch
- **THEN** nenhuma imagem é publicada

#### Scenario: Rerun do mesmo commit
- **WHEN** o `:<sha12>` já existe no GHCR com um digest
- **THEN** nada é enviado de novo e `:main` e `IMAGENS.lock` usam o digest original

#### Scenario: Rerun de commit antigo
- **WHEN** o commit não é mais o topo de `origin/main`
- **THEN** só `:<sha12>` é publicado, `:main` não se move e há um aviso

#### Scenario: GHCR indisponível
- **WHEN** login ou push falham nas 3 tentativas
- **THEN** o passo emite o aviso explícito, o job não fica vermelho e `:main` não muda

#### Scenario: Validação falha
- **WHEN** o job de validação falha
- **THEN** nada é publicado e `:main` não muda

### Requirement: Publicação independe do resultado do deploy por SSH
O passo de publicação no GHCR MUST rodar mesmo quando um passo SSH anterior falhou, para que o puxador tenha o que buscar justo quando o SSH está fora. Seu `if` MUST ser `${{ !cancelled() && github.ref == 'refs/heads/main' && steps.construir.outcome == 'success' }}`, o passo "Construir imagens" MUST ter `id: construir` e a publicação MUST usar apenas as imagens locais do build e variáveis do runner. O job MUST continuar vermelho quando o SSH falha. O deploy por SSH MUST tolerar timeouts: todo array `ssh`/`scp` com `ConnectTimeout=20`, `ConnectionAttempts=5`, `ServerAliveInterval=15` e `ServerAliveCountMax=4`, e a primeira conexão com até 5 tentativas e espera de 20 s entre elas.

#### Scenario: SSH falha mas publica
- **WHEN** o build passa na `main` e "Preparar diretório na VPS" falha por timeout
- **THEN** as imagens e o pacote são publicados no GHCR e o job termina vermelho

#### Scenario: Build falha e nada publica
- **WHEN** o passo "Construir imagens" falha
- **THEN** o passo de publicação é pulado e nada é publicado

#### Scenario: Fora da main não publica
- **WHEN** o workflow roda em outra branch por `workflow_dispatch`
- **THEN** o job de deploy não executa e nada é publicado

### Requirement: Pacote de deploy versionado
O workflow MUST publicar `ghcr.io/arthur-markowicz/controle-gastos-deploy:<sha12>` e `:main` (`FROM scratch`) contendo na raiz exatamente `compose.yaml`, `VERSION` (sha12), `VERSION_FULL` (`GITHUB_SHA` de 40 hex), `IMAGENS.lock` (uma linha `<serviço>=<repo-ghcr>@sha256:<64hex>` por serviço, gerada DEPOIS do push das imagens), `registrar-versao.sh`, `rollback.sh` e `deploy-hook.sh`, e MUST validar o compose com `docker compose config --quiet` antes de publicar qualquer tag. A tag `main` do pacote MUST ser a última a ser atualizada.

#### Scenario: Pacote válido
- **WHEN** o compose do commit é válido
- **THEN** o pacote traz `VERSION` igual ao sha12 e scripts executáveis

#### Scenario: Lock inválido
- **WHEN** o `IMAGENS.lock` não tem as linhas `backend=` e `web=` por digest `sha256` de 64 hex, ou `GITHUB_SHA` não tem 40 hex e não começa com o sha12
- **THEN** o pacote não é montado

#### Scenario: Compose inválido
- **WHEN** o compose não passa em `config --quiet`
- **THEN** o pacote não é montado e nenhuma tag é publicada

### Requirement: Convivência com o deploy por SSH
Enquanto o puxador não estiver ativo, o deploy por SSH existente MUST continuar funcionando sem alteração de comportamento, e o compose MUST resolver as imagens `latest` quando `APP_VERSION` não estiver definida. A permissão `packages: write` MUST existir apenas no job que publica. Durante a convivência o deploy por SSH MUST criar o marcador `/srv/controle-gastos/.deploy-ssh-ativo` (que faz o puxador recusar agir) e MUST exportar `APP_VERSION=latest`. As constantes de produção MUST ter uma única fonte (`infra/deploy/constantes-producao.env`), lida pelo `deploy.yml` e pelo `sincronizar-env`.

#### Scenario: Deploy atual sem APP_VERSION
- **WHEN** o compose é resolvido sem `APP_VERSION`
- **THEN** as imagens são `controle-gastos-backend:latest` e `controle-gastos-web:latest`

#### Scenario: Versão selecionada
- **WHEN** `APP_VERSION=0123456789ab`
- **THEN** o compose usa a tag `0123456789ab` nas duas imagens

### Requirement: Passos específicos no hook
O `deploy-hook.sh pre-up <sha12>` MUST subir o PostgreSQL e aplicar a senha atual ao role sem expô-la em argumento, saída ou stdin, e MUST sair com código diferente de zero (abortando o deploy) quando uma imagem, o compose ou o banco falhar.

#### Scenario: Hook saudável
- **WHEN** as imagens locais existem e o PostgreSQL fica saudável
- **THEN** o `ALTER ROLE` é aplicado e o hook sai com 0

#### Scenario: Imagem ausente
- **WHEN** uma imagem `controle-gastos-<serviço>:<sha12>` não existe localmente
- **THEN** o hook sai com 1 sem subir nenhum container
