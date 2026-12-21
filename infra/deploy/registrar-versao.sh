#!/usr/bin/env bash
# Registra a versão implantada (.current/.previous) e mantém só as 3 últimas imagens por serviço.
# A retenção só enxerga o repositório local `controle-gastos-*`: tags `ghcr.io/...` e imagens de outros projetos nunca são tocadas.
# A tag do GHCR que o puxador baixou é removida por ele mesmo, depois do retag para o nome local (vps-infra).
# Uso: registrar-versao.sh <sha12>   (chamado pelo deploy só depois dos health checks)
set -Eeuo pipefail
set +x # nunca ecoar valores

BASE_DIR=${BASE_DIR:-/srv/controle-gastos}
DOCKER=${DOCKER:-docker}
MANTER=${MANTER:-3}

if [ "$#" -ne 1 ] || ! [[ $1 =~ ^[0-9a-f]{12}$ ]]; then
  echo "uso: registrar-versao.sh <sha de 12 caracteres hexadecimais>" >&2
  exit 2
fi
sha=$1

lê() { if [ -f "$BASE_DIR/$1" ]; then cat "$BASE_DIR/$1"; fi; }
# Arquivo temporário + mv: nunca fica um .current pela metade.
grava() { printf '%s\n' "$2" > "$BASE_DIR/$1.tmp.$$" && mv -f -- "$BASE_DIR/$1.tmp.$$" "$BASE_DIR/$1"; }

atual=$(lê .current)
if [ "$atual" != "$sha" ]; then
  # Primeiro deploy: sem .current não há o que promover a .previous.
  [ -z "$atual" ] || grava .previous "$atual"
  grava .current "$sha"
fi

prev=$(lê .previous)
for repo in controle-gastos-backend controle-gastos-web; do
  # Só tags de 12 hex (nunca latest); mais novas primeiro, pela data de criação.
  { "$DOCKER" image ls --format '{{.CreatedAt}}|{{.Tag}}' "$repo" || true; } \
    | sort -r | cut -d'|' -f2 | { grep -E '^[0-9a-f]{12}$' || true; } \
    | tail -n +"$((MANTER + 1))" | while read -r tag; do
      if [ "$tag" = "$sha" ] || [ "$tag" = "$prev" ]; then continue; fi
      "$DOCKER" image rm "$repo:$tag" >/dev/null || echo "AVISO: não removi $repo:$tag" >&2
    done
done
echo ">>> Versão registrada: $sha (anterior: ${prev:-nenhuma})"
