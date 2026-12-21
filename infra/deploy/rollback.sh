#!/usr/bin/env bash
# Volta backend e web para a versão anterior (ou a informada), sem build e sem rede.
# Uso: rollback.sh [sha12]   (rodar na VPS como usuário deploy)
set -Eeuo pipefail
set +x # runtime.env tem segredos: nunca ligar xtrace

AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
BASE_DIR=${BASE_DIR:-/srv/controle-gastos}
DOCKER=${DOCKER:-docker}
CURL=${CURL:-curl}
HEALTH_TENTATIVAS=${HEALTH_TENTATIVAS:-60}
HEALTH_INTERVALO=${HEALTH_INTERVALO:-2}
export BASE_DIR DOCKER # o registrar-versao.sh herda

uso() { echo "uso: rollback.sh [sha de 12 caracteres hexadecimais]" >&2; exit 2; }
erro() { echo "ERRO: $*" >&2; exit 1; }

[ "$#" -le 1 ] || uso
alvo=
if [ "$#" -eq 1 ]; then
  [[ $1 =~ ^[0-9a-f]{12}$ ]] || uso
  alvo=$1
fi

# -a: container parado (exited) também conta. Versão REALMENTE em execução (tag da imagem do container backend). Um deploy que falhou no
# health check deixa containers na versão nova com .current antigo; .current não basta.
rodando= estranha=
cid=$("$DOCKER" compose --project-name controle-gastos -f "$BASE_DIR/compose.yaml" ps -aq backend 2>/dev/null | head -n1 || true)
if [ -n "$cid" ]; then
  img=$("$DOCKER" inspect --format '{{.Config.Image}}' "$cid" 2>/dev/null || true)
  if [[ ${img##*:} =~ ^[0-9a-f]{12}$ ]]; then rodando=${img##*:}; else estranha=${img##*:}; fi
fi
registrada=$(cat "$BASE_DIR/.current" 2>/dev/null || true)
atual=${rodando:-$registrada}
divergente=
[ -z "$rodando" ] || [ -z "$registrada" ] || [ "$rodando" = "$registrada" ] || divergente=1

if [ -z "$alvo" ]; then
  # Convivência com o deploy por SSH: containers em `latest` (ou tag ilegível) não dizem qual commit roda; .current é de outro deploy.
  [ -z "$cid" ] || [ -n "$rodando" ] || erro "os containers rodam a imagem '${estranha:-desconhecida}' (deploy por SSH), não uma versão registrada; .current (${registrada:-vazio}) não reflete o que está em execução. Informe a versão: rollback.sh <sha>"
  if [ -n "$divergente" ]; then
    echo "AVISO: em execução $rodando, mas a última versão boa registrada é $registrada (deploy falhou no health check?). Alvo: $registrada."
    alvo=$registrada
  else
    [ -f "$BASE_DIR/.previous" ] || erro "não há versão anterior registrada ($BASE_DIR/.previous); informe a versão: rollback.sh <sha>"
    alvo=$(cat "$BASE_DIR/.previous")
  fi
  [[ $alvo =~ ^[0-9a-f]{12}$ ]] || erro "versão alvo inválida ($alvo); informe a versão: rollback.sh <sha>"
fi
[ "$alvo" != "$atual" ] || erro "a versão $alvo já é a em uso"

echo "ATENÇÃO: migrations Flyway já aplicadas NÃO são revertidas. A versão $alvo precisa ser compatível com o schema atual do banco."
echo ">>> Rollback: ${atual:-desconhecida} -> $alvo"

faltando=
for svc in backend web; do
  "$DOCKER" image inspect "controle-gastos-$svc:$alvo" >/dev/null 2>&1 || faltando="$faltando controle-gastos-$svc:$alvo"
done
[ -z "$faltando" ] || erro "imagem ausente na VPS:$faltando"
[ -f "$BASE_DIR/runtime.env" ] || erro "$BASE_DIR/runtime.env não existe (criado pelo workflow sincronizar-env); execute-o antes"

# Recusa um runtime.env truncado (sem a sentinela) ou com variável obrigatória vazia: o compose cairia nos defaults de teste.
[ "$(tail -n1 "$BASE_DIR/runtime.env")" = "# fim" ] || erro "$BASE_DIR/runtime.env sem a sentinela '# fim' (gravação incompleta); rode o workflow sincronizar-env"
# shellcheck disable=SC1091
. "$BASE_DIR/runtime.env"
for v in POSTGRES_DB POSTGRES_USER POSTGRES_PASSWORD AUTH_JWT_SECRET AUTH_ATTEMPT_HMAC_SECRET AUTH_TOTP_ENCRYPTION_KEY \
  GMAIL_SMTP_USERNAME GMAIL_SMTP_APP_PASSWORD PUBLIC_APP_URL AUTH_ALLOWED_ORIGINS NEXT_PUBLIC_API_URL AUTH_COOKIE_SECURE AUTH_COOKIE_NAME; do
  [ -n "${!v:-}" ] || erro "$v vazio no runtime.env; rode o workflow sincronizar-env"
done
# O runtime.env já traz COMPOSE_DISABLE_ENV_FILE, binds em loopback e as constantes de produção.
export APP_VERSION="$alvo"

"$DOCKER" compose --project-name controle-gastos -f "$BASE_DIR/compose.yaml" up \
  --detach --no-deps --no-build --pull never --force-recreate --wait --wait-timeout 180 backend web \
  || erro "docker compose up falhou; registro .current/.previous mantido"

espera() {
  local i=1
  while ! "$CURL" --fail --silent --show-error "$1" >/dev/null 2>&1; do
    [ "$i" -lt "$HEALTH_TENTATIVAS" ] || erro "$2 não respondeu após o rollback; containers ficaram na versão $alvo, registro .current/.previous mantido"
    i=$((i + 1)); sleep "$HEALTH_INTERVALO"
  done
}
espera http://127.0.0.1:8083/actuator/health/readiness backend
espera http://127.0.0.1:3000/ web

# Deploy falho: .current ainda é a versão antiga. Promove a que estava rodando, para virar .previous.
if [ -n "$divergente" ]; then
  printf '%s\n' "$rodando" > "$BASE_DIR/.current.tmp.$$" && mv -f -- "$BASE_DIR/.current.tmp.$$" "$BASE_DIR/.current"
fi
"$AQUI/registrar-versao.sh" "$alvo"
echo ">>> Rollback concluído: em uso $alvo."
