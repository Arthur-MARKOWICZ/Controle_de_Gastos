#!/bin/sh
set -eu

readonly ROOT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
readonly COMPOSE_FILE="$ROOT_DIR/compose.yaml"
readonly WORKFLOW_FILE="$ROOT_DIR/.github/workflows/deploy.yml"
readonly BACKEND_DOCKERFILE="$ROOT_DIR/backend/Dockerfile"
readonly BACKEND_GRADLE_PROPERTIES="$ROOT_DIR/backend/gradle.properties"
readonly NGINX_HTTP_TEMPLATE="$ROOT_DIR/infra/nginx/controle-gastos.http.conf.template"
readonly NGINX_HTTPS_TEMPLATE="$ROOT_DIR/infra/nginx/controle-gastos.https.conf.template"
readonly INSTALL_SCRIPT="$ROOT_DIR/infra/nginx/install-https.sh"
readonly SYNC_WORKFLOW_FILE="$ROOT_DIR/.github/workflows/sincronizar-env.yml"
readonly SYNC_SCRIPT="$ROOT_DIR/infra/deploy/sincronizar-env.sh"

fail() {
  printf 'ERRO: %s\n' "$1" >&2
  exit 1
}

assert_contains() {
  file=$1
  pattern=$2
  message=$3
  grep -F -- "$pattern" "$file" >/dev/null || fail "$message"
}

for file in "$COMPOSE_FILE" "$WORKFLOW_FILE" "$BACKEND_DOCKERFILE" "$BACKEND_GRADLE_PROPERTIES" "$NGINX_HTTP_TEMPLATE" "$NGINX_HTTPS_TEMPLATE" "$INSTALL_SCRIPT" "$SYNC_WORKFLOW_FILE" "$SYNC_SCRIPT"; do
  test -f "$file" || fail "arquivo obrigatório ausente: $file"
done

assert_contains "$COMPOSE_FILE" 'context: ./backend' 'Compose deve declarar o contexto local de build do backend'
assert_contains "$COMPOSE_FILE" 'context: ./web' 'Compose deve declarar o contexto local de build da web'

readonly RESOLVED_COMPOSE=$(mktemp)
trap 'rm -f "$RESOLVED_COMPOSE"' EXIT HUP INT TERM

POSTGRES_DB=controle_gastos \
POSTGRES_USER=controle_gastos \
POSTGRES_PASSWORD=validation-only-password \
POSTGRES_BIND_ADDRESS=127.0.0.1 \
BACKEND_BIND_ADDRESS=127.0.0.1 \
WEB_BIND_ADDRESS=127.0.0.1 \
AUTH_COOKIE_SECURE=true \
AUTH_COOKIE_NAME=__Secure-refresh_token \
AUTH_JWT_SECRET=validation-only-jwt-secret-at-least-32-bytes \
AUTH_ALLOWED_ORIGINS=https://gastos.example.com \
AUTH_ATTEMPT_HMAC_SECRET=validation-only-attempt-secret-at-least-32-bytes \
NEXT_PUBLIC_API_URL=https://gastos.example.com \
docker compose --project-name controle-gastos -f "$COMPOSE_FILE" config >"$RESOLVED_COMPOSE"

test "$(grep -Fc 'host_ip: 127.0.0.1' "$RESOLVED_COMPOSE")" -eq 4 \
  || fail 'as quatro portas do Compose devem permanecer publicadas apenas em loopback'
assert_contains "$RESOLVED_COMPOSE" 'target: 5432' 'PostgreSQL deve publicar somente sua porta esperada'
assert_contains "$RESOLVED_COMPOSE" 'target: 8080' 'backend deve publicar somente sua porta esperada'
assert_contains "$RESOLVED_COMPOSE" 'target: 3000' 'web deve publicar somente sua porta esperada'
assert_contains "$RESOLVED_COMPOSE" 'AUTH_COOKIE_SECURE: "true"' 'cookie de produção deve exigir HTTPS'
assert_contains "$RESOLVED_COMPOSE" 'AUTH_COOKIE_NAME: __Secure-refresh_token' 'cookie de produção deve usar o prefixo __Secure-'
assert_contains "$RESOLVED_COMPOSE" 'AUTH_ALLOWED_ORIGINS: https://gastos.example.com' 'CORS deve aceitar somente a origem pública'

assert_contains "$WORKFLOW_FILE" 'PUBLIC_APP_URL: ${{ vars.PUBLIC_APP_URL }}' 'workflow deve receber PUBLIC_APP_URL do GitHub Environment'
assert_contains "$WORKFLOW_FILE" 'AUTH_JWT_SECRET: ${{ secrets.AUTH_JWT_SECRET }}' 'workflow deve receber AUTH_JWT_SECRET do GitHub Secrets'
assert_contains "$WORKFLOW_FILE" 'POSTGRES_PASSWORD: ${{ secrets.POSTGRES_PASSWORD }}' 'workflow deve receber POSTGRES_PASSWORD do GitHub Secrets'
assert_contains "$WORKFLOW_FILE" "'bash -se'" 'segredos devem ser enviados pelo stdin do SSH, não na linha de comando'
assert_contains "$WORKFLOW_FILE" "ALTER ROLE %I WITH PASSWORD %L" 'workflow deve aplicar a senha ao volume PostgreSQL já inicializado'
assert_contains "$WORKFLOW_FILE" 'wait_for_http http://127.0.0.1:8083/actuator/health/readiness backend' 'deploy deve aguardar readiness do backend'
assert_contains "$WORKFLOW_FILE" 'build_with_retry' 'deploy deve repetir o docker build quando o Maven Central devolver 429'
assert_contains "$BACKEND_DOCKERFILE" 'until ./gradlew dependencies --no-daemon; do' 'Dockerfile do backend deve repetir o download de dependências após recusa HTTP'
assert_contains "$BACKEND_GRADLE_PROPERTIES" 'systemProp.org.gradle.internal.repository.max.tentatives=10' 'Gradle deve repetir resolução HTTP ao receber 429 do Maven Central'

for template in "$NGINX_HTTP_TEMPLATE" "$NGINX_HTTPS_TEMPLATE"; do
  assert_contains "$template" '__PUBLIC_APP_DOMAIN__' "template Nginx deve possuir o placeholder de domínio: $template"
  assert_contains "$template" 'access_log off;' "site não deve persistir IP e rota em access log sem retenção definida: $template"
done

assert_contains "$NGINX_HTTP_TEMPLATE" 'return 503;' 'estágio HTTP não deve expor a aplicação antes do certificado'
assert_contains "$NGINX_HTTPS_TEMPLATE" 'proxy_pass http://127.0.0.1:8080;' 'Nginx deve encaminhar /api ao backend somente após habilitar TLS'
assert_contains "$NGINX_HTTPS_TEMPLATE" 'proxy_pass http://127.0.0.1:3000;' 'Nginx deve encaminhar a web ao Next.js somente após habilitar TLS'
assert_contains "$NGINX_HTTPS_TEMPLATE" 'proxy_set_header X-Forwarded-For $remote_addr;' 'Nginx não deve aceitar cadeia X-Forwarded-For fornecida pelo cliente'
assert_contains "$NGINX_HTTPS_TEMPLATE" 'client_body_buffer_size 1m;' 'upload de extrato não pode ir para arquivo temporário no Nginx (ADR-0044)'
assert_contains "$NGINX_HTTPS_TEMPLATE" 'listen 443 ssl;' 'configuração final deve publicar HTTPS'
assert_contains "$NGINX_HTTPS_TEMPLATE" 'return 308 https://__PUBLIC_APP_DOMAIN__$request_uri;' 'HTTP deve redirecionar para o domínio configurado'

# Deploy por pull (ADR-0041): imagens por versão, publicação só na main, pacote de deploy e env sincronizado à parte.
assert_contains "$COMPOSE_FILE" 'image: controle-gastos-backend:${APP_VERSION:-latest}' 'imagem do backend deve usar APP_VERSION, com latest como padrão do deploy atual'
assert_contains "$COMPOSE_FILE" 'image: controle-gastos-web:${APP_VERSION:-latest}' 'imagem da web deve usar APP_VERSION, com latest como padrão do deploy atual'
assert_contains "$RESOLVED_COMPOSE" 'image: controle-gastos-backend:latest' 'sem APP_VERSION o Compose deve resolver latest (deploy por SSH inalterado)'
APP_VERSION=0123456789ab docker compose --project-name controle-gastos -f "$COMPOSE_FILE" config | grep -F 'image: controle-gastos-web:0123456789ab' >/dev/null \
  || fail 'APP_VERSION deve selecionar a tag da imagem da web'
assert_contains "$WORKFLOW_FILE" '--tag controle-gastos-backend:"$SHA12"' 'build deve marcar o backend também com o sha12'
assert_contains "$WORKFLOW_FILE" 'org.opencontainers.image.source=https://github.com/$GITHUB_REPOSITORY' 'imagens devem levar o label source (vínculo do pacote ao repositório)'
test "$(grep -Fc 'packages: write' "$WORKFLOW_FILE")" -eq 1 || fail 'packages: write deve aparecer uma única vez (no job que publica)'
awk '/^jobs:/{exit} /packages: write/{bad=1} END{exit bad}' "$WORKFLOW_FILE" || fail 'packages: write não pode ser permissão global do workflow'
assert_contains "$WORKFLOW_FILE" "docker image save controle-gastos-backend:latest" 'deploy por SSH deve continuar enviando latest na fase de convivência'
# Todo SSH/publicação só na main: o job deploy e o passo de publicação, amarrados ao `if` (workflow_dispatch aceita qualquer branch).
awk '/^  deploy:/{f=1} f&&/^    steps:/{exit} f&&/^    if: github.ref == .refs\/heads\/main.$/{ok=1} END{exit !ok}' "$WORKFLOW_FILE" \
  || fail "o job deploy deve ter if: github.ref == 'refs/heads/main'"
PASSO=$(awk '/^      - name: Publicar imagens/{f=1} f&&/^      - name:/&&!/Publicar imagens/{exit} f{print}' "$WORKFLOW_FILE")
for trecho in "if: \${{ !cancelled() && github.ref == 'refs/heads/main' && steps.construir.outcome == 'success' }}" 'continue-on-error: true' 'timeout-minutes: 10' 'publicar-ghcr.sh'; do
  printf '%s\n' "$PASSO" | grep -F -- "$trecho" >/dev/null || fail "o passo de publicação no GHCR deve conter: $trecho"
done
# A publicação vem DEPOIS do deploy por SSH (produção primeiro).
l_ssh=$(grep -nF "'bash -se'" "$WORKFLOW_FILE" | tail -n1 | cut -d: -f1); l_pub=$(grep -nF 'name: Publicar imagens' "$WORKFLOW_FILE" | head -n1 | cut -d: -f1)
test -n "$l_ssh" -a -n "$l_pub" && test "$l_ssh" -lt "$l_pub" || fail 'o passo de publicação no GHCR deve vir depois do passo de deploy por SSH'
# Publicação independe do SSH: o build tem id, e roda mesmo com SSH falho (!cancelled), só com build ok e na main.
test "$(grep -Fc 'id: construir' "$WORKFLOW_FILE")" -eq 1 || fail 'o passo Construir imagens deve ter id: construir (único)'
awk '/^      - name: Construir imagens/{f=1;next} f&&/^      - name:/{exit} f&&/^        id: construir$/{ok=1} END{exit !ok}' "$WORKFLOW_FILE" \
  || fail 'id: construir deve pertencer ao passo Construir imagens'
l_build=$(grep -nF 'name: Construir imagens' "$WORKFLOW_FILE" | head -n1 | cut -d: -f1)
test "$l_build" -lt "$l_ssh" || fail 'o build deve vir antes dos passos SSH'
# SSH tolerante a timeout em todos os arrays ssh/scp e laço de 5 tentativas na primeira conexão.
test "$(grep -Ec '(SSH|SCP)=\(' "$WORKFLOW_FILE")" -ge 3 || fail 'esperados ao menos 3 arrays SSH/SCP no deploy.yml'
for opt in 'ConnectTimeout=20' 'ConnectionAttempts=5' 'ServerAliveInterval=15' 'ServerAliveCountMax=4'; do
  test "$(grep -Ec "(SSH|SCP)=\(.*$opt" "$WORKFLOW_FILE")" -eq "$(grep -Ec '(SSH|SCP)=\(' "$WORKFLOW_FILE")" || fail "todo array SSH/SCP deve ter -o $opt"
done
assert_contains "$WORKFLOW_FILE" 'for tentativa in 1 2 3 4 5; do' 'a primeira conexão SSH deve ter laço de 5 tentativas'
assert_contains "$WORKFLOW_FILE" 'SSH sem resposta (tentativa $tentativa/5); aguardando 20s.' 'laço deve avisar cada tentativa sem resposta'
# constantes-producao.env: só NOME=valor (sem comentários/brancos/espaços); quem carrega ignora comentários e brancos.
CONSTANTES="$ROOT_DIR/infra/deploy/constantes-producao.env"
test -s "$CONSTANTES" || fail 'constantes-producao.env vazio ou ausente'
! grep -Evq '^[A-Z_][A-Z0-9_]*=[^[:space:]]+$' "$CONSTANTES" || fail 'constantes-producao.env só pode conter linhas NOME=valor'
assert_contains "$WORKFLOW_FILE" "grep -Ev '^(#|\$)' infra/deploy/constantes-producao.env" 'deploy.yml deve ignorar comentários e brancos das constantes'
assert_contains "$SYNC_SCRIPT" "grep -Ev '^(#|\$)'" 'sincronizar-env deve ignorar comentários e brancos das constantes'
# Constantes de produção e marcador da convivência: fonte única em infra/deploy/constantes-producao.env.
assert_contains "$WORKFLOW_FILE" 'infra/deploy/constantes-producao.env' 'deploy.yml deve ler as constantes de produção do arquivo único'
assert_contains "$SYNC_SCRIPT" 'constantes-producao.env' 'sincronizar-env deve ler as constantes de produção do arquivo único'
! grep -F 'export COMPOSE_DISABLE_ENV_FILE=1' "$WORKFLOW_FILE" >/dev/null || fail 'constantes de produção não devem ser duplicadas no deploy.yml'
assert_contains "$WORKFLOW_FILE" 'touch /srv/controle-gastos/.deploy-ssh-ativo' 'deploy por SSH deve criar o marcador de convivência'
assert_contains "$WORKFLOW_FILE" 'export APP_VERSION=latest' 'deploy por SSH deve fixar APP_VERSION=latest'
# Publicação: dono do GHCR derivado, e ordem sha12 -> main -> pacote por último.
PUB="$ROOT_DIR/infra/deploy/publicar-ghcr.sh"
assert_contains "$PUB" '${GITHUB_REPOSITORY_OWNER,,}' 'o dono do GHCR deve ser derivado de GITHUB_REPOSITORY_OWNER em minúsculas'
! grep -F 'arthur-markowicz' "$PUB" >/dev/null || fail 'publicar-ghcr.sh não deve fixar o dono do GHCR'
linha() { grep -nF -- "$1" "$PUB" | head -n1 | cut -d: -f1; }
l_be=$(linha 'publica_sha12 "$backend"'); l_web=$(linha 'publica_sha12 "$web"'); l_lock=$(linha 'lock="$RUNNER_TEMP/IMAGENS.lock"')
l_mont=$(linha '"$MONTAR" "$sha12"'); l_pushp=$(linha 'push "$pacote:$sha12"'); l_main=$(linha 'for repo in "$backend" "$web" "$pacote"')
test -n "$l_be" -a -n "$l_web" -a -n "$l_lock" -a -n "$l_mont" -a -n "$l_pushp" -a -n "$l_main" || fail 'marcadores da publicação não encontrados em publicar-ghcr.sh'
test "$l_be" -lt "$l_web" -a "$l_web" -lt "$l_lock" -a "$l_lock" -lt "$l_mont" -a "$l_mont" -lt "$l_pushp" -a "$l_pushp" -lt "$l_main" \
  || fail 'ordem de publicação deve ser: sha12 das imagens -> IMAGENS.lock -> pacote sha12 -> main (pacote por último)'
assert_contains "$PUB" 'ls-remote' 'main só deve avançar quando o commit é o topo da origin/main'
assert_contains "$SYNC_WORKFLOW_FILE" 'workflow_dispatch:' 'sincronizar-env deve ser acionado manualmente'
assert_contains "$SYNC_WORKFLOW_FILE" "if: github.ref == 'refs/heads/main'" 'sincronizar-env deve rodar somente na main'
assert_contains "$SYNC_WORKFLOW_FILE" 'environment: production' 'sincronizar-env deve usar o environment production'
assert_contains "$SYNC_WORKFLOW_FILE" 'POSTGRES_PASSWORD: ${{ secrets.POSTGRES_PASSWORD }}' 'sincronizar-env deve receber os secrets do GitHub'
assert_contains "$SYNC_WORKFLOW_FILE" 'contents: read' 'sincronizar-env deve ter permissão mínima'
! grep -F 'packages: write' "$SYNC_WORKFLOW_FILE" >/dev/null || fail 'sincronizar-env não precisa de packages: write'
assert_contains "$SYNC_SCRIPT" 'ConnectTimeout=' 'sincronizar-env deve limitar o tempo de conexão SSH'
assert_contains "$SYNC_SCRIPT" 'ServerAliveInterval=' 'sincronizar-env deve detectar conexão morta'
assert_contains "$SYNC_SCRIPT" 'umask 077' 'runtime.env deve ser gravado com permissão 0600'
assert_contains "$SYNC_SCRIPT" "tail -n1 runtime.env.new" 'runtime.env só vira definitivo com a sentinela conferida no remoto'
bash -n "$ROOT_DIR"/infra/deploy/*.sh
bash "$ROOT_DIR/infra/deploy/test.sh" >/dev/null || fail 'infra/deploy/test.sh falhou'

sh -n "$INSTALL_SCRIPT"
assert_contains "$INSTALL_SCRIPT" 'vps-certbot-renew.timer' 'instalador deve habilitar a renovação automática do Certbot'
assert_contains "$INSTALL_SCRIPT" 'OnCalendar=*-*-* 00,12:00:00' 'instalador deve verificar renovação duas vezes ao dia'
assert_contains "$INSTALL_SCRIPT" 'rollback_on_error' 'instalador deve restaurar a configuração anterior quando falhar'

printf 'Configuração de produção validada.\n'
