#!/usr/bin/env bash
# Passo específico do Gastos do deploy por pull: sobe o PostgreSQL e aplica a senha atual à role.
# Uso: deploy-hook.sh pre-up <sha12>   (chamado pelo puxador depois do pull e antes do `compose up`)
# Ambiente: BASE_DIR e as variáveis do runtime.env (POSTGRES_DB, POSTGRES_USER, POSTGRES_PASSWORD).
# O nginx/HTTPS não faz parte do ciclo de versão (infra/nginx/install-https.sh, manual) e fica de fora.
set -Eeuo pipefail
set +x # o ambiente tem segredos: nunca ligar xtrace

BASE_DIR=${BASE_DIR:-/srv/controle-gastos}
DOCKER=${DOCKER:-docker}
uso() { echo "uso: deploy-hook.sh pre-up <sha de 12 caracteres hexadecimais>" >&2; exit 2; }
erro() { echo "ERRO: $*" >&2; exit 1; }

{ [ "$#" -eq 2 ] && [ "$1" = pre-up ] && [[ $2 =~ ^[0-9a-f]{12}$ ]]; } || uso
sha=$2

# Recusa um runtime.env truncado (sem a sentinela) ou com variável obrigatória vazia: o compose cairia nos defaults de teste.
[ "$(tail -n1 "$BASE_DIR/runtime.env" 2>/dev/null)" = "# fim" ] || erro "$BASE_DIR/runtime.env ausente ou sem a sentinela '# fim' (gravação incompleta)"
for v in POSTGRES_DB POSTGRES_USER POSTGRES_PASSWORD AUTH_JWT_SECRET AUTH_ATTEMPT_HMAC_SECRET AUTH_TOTP_ENCRYPTION_KEY \
  GMAIL_SMTP_USERNAME GMAIL_SMTP_APP_PASSWORD PUBLIC_APP_URL AUTH_ALLOWED_ORIGINS NEXT_PUBLIC_API_URL AUTH_COOKIE_SECURE AUTH_COOKIE_NAME; do
  [ -n "${!v:-}" ] || erro "$v ausente ou vazio no ambiente (runtime.env)"
done
[[ $POSTGRES_DB =~ ^[A-Za-z0-9_]+$ ]] || erro "POSTGRES_DB aceita apenas letras, números e underscore"
[[ $POSTGRES_USER =~ ^[A-Za-z0-9_]+$ ]] || erro "POSTGRES_USER aceita apenas letras, números e underscore"
[ -f "$BASE_DIR/compose.yaml" ] || erro "$BASE_DIR/compose.yaml não existe"

for svc in backend web; do
  "$DOCKER" image inspect "controle-gastos-$svc:$sha" >/dev/null 2>&1 || erro "imagem ausente na VPS: controle-gastos-$svc:$sha"
done

export COMPOSE_DISABLE_ENV_FILE=1 APP_VERSION="$sha"
compose=("$DOCKER" compose --project-name controle-gastos -f "$BASE_DIR/compose.yaml")
"$DOCKER" image inspect postgres:18-alpine >/dev/null 2>&1 || "$DOCKER" pull postgres:18-alpine
"${compose[@]}" config --quiet || erro "compose.yaml inválido"
"${compose[@]}" up --detach --no-build --pull never --wait --wait-timeout 120 postgres
# Variáveis da imagem não mudam um volume já inicializado: aplica a senha atual à role (ADR-0012).
# A senha chega pelo ambiente do container (\getenv), nunca por argumento nem stdin.
printf '%s\n' \
  '\getenv role POSTGRES_USER' \
  '\getenv password POSTGRES_PASSWORD' \
  "SELECT format('ALTER ROLE %I WITH PASSWORD %L', :'role', :'password') \gexec" \
  | "${compose[@]}" exec --no-TTY postgres \
      psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" --no-password --set ON_ERROR_STOP=1
echo ">>> Hook pre-up concluído para $sha."
