## ADDED Requirements

### Requirement: Sincronização manual do env de produção
O repositório MUST ter um workflow acionado somente por `workflow_dispatch` que grave `/srv/controle-gastos/runtime.env` na VPS a partir dos secrets do GitHub, com as mesmas validações do deploy atual, escrita atômica, permissão `0600` e SSH com `ConnectTimeout`, `ConnectionAttempts` e `ServerAliveInterval`/`ServerAliveCountMax`. O workflow MUST rodar somente em `refs/heads/main` com `environment: production`. A conexão MUST ser repetida apenas no exit 255 do ssh; qualquer outro código aborta mostrando a causa. A última linha do stream MUST ser a sentinela `# fim`, conferida no remoto (`tail -n1`) antes do `mv`; um `runtime.env.new` antigo MUST ser removido antes e ao sair.

#### Scenario: Segredo rotacionado
- **WHEN** o workflow é acionado depois de alterar um secret
- **THEN** o `runtime.env` na VPS contém o valor novo, é `0600` e substitui o anterior de forma atômica

#### Scenario: Valor inválido
- **WHEN** algum valor tem quebra de linha, `PUBLIC_APP_URL` não é `https://` com domínio puro, `POSTGRES_DB`/`POSTGRES_USER` têm caracteres fora de `[A-Za-z0-9_]`, ou `AUTH_JWT_SECRET`/`AUTH_ATTEMPT_HMAC_SECRET` têm menos de 32 caracteres
- **THEN** o workflow falha antes de qualquer SSH e o `runtime.env` da VPS não muda

#### Scenario: Stream truncado
- **WHEN** o stream chega ao remoto sem a sentinela `# fim`
- **THEN** o comando remoto sai com 1, o `runtime.env` anterior permanece intacto e não sobra `.new`

#### Scenario: Conexão falha
- **WHEN** a conexão SSH expira
- **THEN** o script tenta de novo algumas vezes e, se todas falharem, sai com erro sem alterar o arquivo da VPS

#### Scenario: Segredos fora de logs e argumentos
- **WHEN** o workflow roda
- **THEN** nenhum valor de segredo aparece em argumento de comando ou na saída; o conteúdo segue pelo stdin do SSH

### Requirement: Constantes de produção no runtime.env
O `runtime.env` MUST conter também as constantes de produção que o compose exige (`COMPOSE_DISABLE_ENV_FILE`, binds em `127.0.0.1`, `AUTH_COOKIE_SECURE`, `AUTH_COOKIE_NAME`, `AUTH_ALLOWED_ORIGINS`, `NEXT_PUBLIC_API_URL`, `AUTH_PASSWORD_RESET_MAIL_ENABLED`) e MUST NOT conter `APP_VERSION`.

#### Scenario: Origem derivada
- **WHEN** `PUBLIC_APP_URL=https://gastos.exemplo.com`
- **THEN** `AUTH_ALLOWED_ORIGINS` e `NEXT_PUBLIC_API_URL` no arquivo valem esse mesmo valor

### Requirement: Consumidores recusam env incompleto
`deploy-hook.sh`, `rollback.sh` e o puxador MUST recusar um `runtime.env` ausente, sem a sentinela `# fim` ou com variável obrigatória vazia (`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `AUTH_JWT_SECRET`, `AUTH_ATTEMPT_HMAC_SECRET`, `AUTH_TOTP_ENCRYPTION_KEY`, `GMAIL_SMTP_USERNAME`, `GMAIL_SMTP_APP_PASSWORD`, `PUBLIC_APP_URL`, `AUTH_ALLOWED_ORIGINS`, `NEXT_PUBLIC_API_URL`, `AUTH_COOKIE_SECURE`, `AUTH_COOKIE_NAME`), sem tocar nos containers.

#### Scenario: Arquivo truncado
- **WHEN** o `runtime.env` não termina em `# fim`
- **THEN** o script sai com 1 antes de qualquer `compose up`

#### Scenario: Variável vazia
- **WHEN** `AUTH_JWT_SECRET` está vazia no arquivo
- **THEN** o script sai com 1 nomeando a variável
