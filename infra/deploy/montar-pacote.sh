#!/usr/bin/env bash
# Monta o diretório do pacote de deploy (vira a imagem `controle-gastos-deploy:<sha12>`, FROM scratch).
# Uso: montar-pacote.sh <sha12> <diretório-novo>   (ORIGEM = raiz do repositório; padrão: a deste script)
#      montar-pacote.sh --validar                  (só valida o compose, antes de qualquer push)
# Ambiente do modo de montagem: GITHUB_SHA (40 hex, começa com o sha12) e IMAGENS_LOCK (arquivo com uma linha
# `backend=<repo>@sha256:<64hex>` e outra `web=...`, gerado DEPOIS do push das imagens).
# Conteúdo: compose.yaml VERSION VERSION_FULL IMAGENS.lock registrar-versao.sh rollback.sh deploy-hook.sh (lista fixa; o puxador copia só ela).
set -Eeuo pipefail
DOCKER=${DOCKER:-docker}
AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
ORIGEM=${ORIGEM:-$(cd "$AQUI/../.." && pwd)}
erro() { echo "ERRO: $*" >&2; exit 1; }

validar_compose() {
  # Valores só de validação (como o deploy atual): o compose precisa resolver com o ambiente de produção.
  COMPOSE_DISABLE_ENV_FILE=1 APP_VERSION=000000000000 POSTGRES_PASSWORD=validation-only-password \
    AUTH_JWT_SECRET=validation-only-jwt-secret-at-least-32-bytes AUTH_ALLOWED_ORIGINS=https://gastos.example.com \
    NEXT_PUBLIC_API_URL=https://gastos.example.com \
    "$DOCKER" compose --project-name controle-gastos -f "$ORIGEM/compose.yaml" config --quiet \
    || erro "compose.yaml reprovado em config --quiet"
}

if [ "$#" -eq 1 ] && [ "$1" = --validar ]; then validar_compose; exit 0; fi
{ [ "$#" -eq 2 ] && [[ $1 =~ ^[0-9a-f]{12}$ ]]; } || { echo "uso: montar-pacote.sh <sha12> <diretório-novo> | --validar" >&2; exit 2; }
sha=$1 destino=$2

[ ! -e "$destino" ] || erro "destino já existe: $destino"
for a in "$ORIGEM/compose.yaml" "$ORIGEM/infra/deploy/registrar-versao.sh" "$ORIGEM/infra/deploy/rollback.sh" "$ORIGEM/infra/deploy/deploy-hook.sh"; do
  [ -f "$a" ] || erro "arquivo do pacote ausente: ${a#"$ORIGEM"/}"
done
[[ ${GITHUB_SHA:-} =~ ^[0-9a-f]{40}$ ]] || erro "GITHUB_SHA deve ter 40 hexadecimais minúsculos"
[ "${GITHUB_SHA:0:12}" = "$sha" ] || erro "GITHUB_SHA não corresponde ao sha12 informado"
[ -f "${IMAGENS_LOCK:-}" ] || erro "IMAGENS_LOCK ausente (gere depois do push das imagens)"
linhas=$(wc -l < "$IMAGENS_LOCK")
[ "$linhas" -eq 2 ] && grep -Eq '^backend=ghcr\.io/[a-z0-9][a-z0-9._/-]*@sha256:[0-9a-f]{64}$' "$IMAGENS_LOCK" \
  && grep -Eq '^web=ghcr\.io/[a-z0-9][a-z0-9._/-]*@sha256:[0-9a-f]{64}$' "$IMAGENS_LOCK" \
  || erro "IMAGENS_LOCK inválido: esperado backend=<repo>@sha256:<64hex> e web=<repo>@sha256:<64hex>, uma linha cada"
validar_compose

tmp=$(mktemp -d "${destino%/}.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
cp "$ORIGEM/compose.yaml" "$tmp/compose.yaml"
cp "$ORIGEM"/infra/deploy/{registrar-versao.sh,rollback.sh,deploy-hook.sh} "$tmp/"
chmod 0755 "$tmp"/*.sh
printf '%s\n' "$sha" > "$tmp/VERSION"
printf '%s\n' "$GITHUB_SHA" > "$tmp/VERSION_FULL"
cp "$IMAGENS_LOCK" "$tmp/IMAGENS.lock"
mv -- "$tmp" "$destino"
trap - EXIT
echo ">>> Pacote $sha montado em $destino"
