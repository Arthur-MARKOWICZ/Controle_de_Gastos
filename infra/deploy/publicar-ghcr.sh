#!/usr/bin/env bash
# Publica backend, web e o pacote de deploy no GHCR (ADR-0041), depois do deploy por SSH. Roda no runner, na raiz do repositório.
# Ordem: login (3 tentativas) -> :<sha12> do backend e da web -> IMAGENS.lock -> pacote :<sha12> -> :main (backend, web, pacote por último).
# Ambiente: GITHUB_SHA, GITHUB_REPOSITORY, GITHUB_REPOSITORY_OWNER, GHCR_USER, GHCR_TOKEN, RUNNER_TEMP;
#           DOCKER, GIT, TENTATIVAS e PAUSA (testes). Falha (inclusive a consulta ao topo da main) => exit 1 + ::warning:: (o passo usa continue-on-error: produção já foi atualizada por SSH).
set -Eeuo pipefail
set +x # o token nunca vai a xtrace

DOCKER=${DOCKER:-docker}
GIT=${GIT:-git}
TENTATIVAS=${TENTATIVAS:-3}
PAUSA=${PAUSA:-10}
AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
RAIZ=$(cd "$AQUI/../.." && pwd)
MONTAR=${MONTAR:-$AQUI/montar-pacote.sh}
erro() { echo "ERRO: $*" >&2; exit 1; }
trap 'rc=$?; [ -z "${logado:-}" ] || "$DOCKER" logout ghcr.io >/dev/null 2>&1 || true; [ "$rc" -eq 0 ] || echo "::warning::produção atualizada pelo SSH; publicação no GHCR falhou (exit $rc)"' EXIT

[[ ${GITHUB_SHA:-} =~ ^[0-9a-f]{40}$ ]] || erro "GITHUB_SHA deve ter 40 hexadecimais minúsculos"
for v in GITHUB_REPOSITORY GITHUB_REPOSITORY_OWNER GHCR_USER GHCR_TOKEN RUNNER_TEMP; do [ -n "${!v:-}" ] || erro "$v ausente"; done
sha12=${GITHUB_SHA:0:12}
dono=${GITHUB_REPOSITORY_OWNER,,} # o GHCR exige minúsculas
backend=ghcr.io/$dono/controle-gastos-backend web=ghcr.io/$dono/controle-gastos-web pacote=ghcr.io/$dono/controle-gastos-deploy

tenta() { # tenta <comando...>: repete em falha de rede/registry
  local i=1
  until "$@"; do
    [ "$i" -lt "$TENTATIVAS" ] || return 1
    echo "AVISO: '$1' falhou (tentativa $i/$TENTATIVAS)" >&2; i=$((i + 1)); sleep "$PAUSA"
  done
}
# existe <ref>: 0 = publicada, 1 = inexistente; qualquer outro erro (rede, permissão) aborta em vez de ser tratado como "não existe".
# Os textos de "não existe" vêm do buildx/registry; confirmar no primeiro run real (docs/deploy). Erro de acesso/rede vence.
existe() {
  local out
  if out=$("$DOCKER" buildx imagetools inspect "$1" 2>&1); then return 0; fi
  case "${out,,}" in
    *denied* | *unauthorized* | *forbidden* | *timeout* | *connection*) ;;
    *"manifest unknown"* | *manifest_unknown* | *"name unknown"* | *name_unknown* | *"not found"* | *"no such manifest"*) return 1 ;;
  esac
  erro "não foi possível consultar $1: $out"
}
# O :<sha12> nunca é sobrescrito com outro digest: se já existe (rerun do mesmo commit), mantém o publicado.
publica_sha12() { # <repo> <tag-local>
  if existe "$1:$sha12"; then echo ">>> $1:$sha12 já publicada; mantida"; return 0; fi
  "$DOCKER" tag "$2" "$1:$sha12"
  tenta "$DOCKER" push "$1:$sha12" || erro "push de $1:$sha12 falhou"
}
digest() { "$DOCKER" buildx imagetools inspect "$1:$sha12" --format '{{.Manifest.Digest}}'; }

"$MONTAR" --validar
login() { printf '%s' "$GHCR_TOKEN" | "$DOCKER" login ghcr.io --username "$GHCR_USER" --password-stdin; }
tenta login || erro "login no GHCR falhou"
logado=1

publica_sha12 "$backend" "controle-gastos-backend:$sha12"
publica_sha12 "$web" "controle-gastos-web:$sha12"

lock="$RUNNER_TEMP/IMAGENS.lock"
for s in backend web; do
  repo=${!s}; d=$(digest "$repo")
  [[ $d =~ ^sha256:[0-9a-f]{64}$ ]] || erro "digest inválido para $repo:$sha12"
  echo "$s=$repo@$d"
done > "$lock"

IMAGENS_LOCK=$lock "$MONTAR" "$sha12" "$RUNNER_TEMP/pacote"
if existe "$pacote:$sha12"; then
  echo ">>> $pacote:$sha12 já publicado; mantido"
else
  "$DOCKER" build --label "org.opencontainers.image.source=https://github.com/$GITHUB_REPOSITORY" \
    --tag "$pacote:$sha12" --file "$AQUI/Dockerfile" "$RUNNER_TEMP/pacote"
  tenta "$DOCKER" push "$pacote:$sha12" || erro "push de $pacote:$sha12 falhou"
fi

# :main só avança quando este commit ainda é o topo da main (um rerun de commit antigo não leva :main para trás).
# Consulta que falha (rede/permissão) é diferente de "não é o topo": a primeira falha o script; a segunda só publica :<sha12>.
auth=$(printf 'x-access-token:%s' "$GHCR_TOKEN" | base64 -w0)
echo "::add-mask::$auth"
consulta_topo() {
  GIT_CONFIG_COUNT=1 GIT_CONFIG_KEY_0=http.extraheader GIT_CONFIG_VALUE_0="Authorization: basic $auth" \
    "$GIT" ls-remote "https://github.com/$GITHUB_REPOSITORY.git" refs/heads/main 2>/dev/null | cut -f1
}
topo=$(tenta consulta_topo) || erro "consulta à main de origin falhou após $TENTATIVAS tentativas; :main não foi movida"
if [ "$topo" != "$GITHUB_SHA" ]; then
  echo "::warning::$sha12 não é o topo atual da main (${topo:-desconhecido}); publicado só como :$sha12, :main não foi movida"
  exit 0
fi
# `main` por último, e a do pacote por fim: é a tag que o puxador consulta, e as imagens já existem.
for repo in "$backend" "$web" "$pacote"; do
  tenta "$DOCKER" buildx imagetools create --tag "$repo:main" "$repo:$sha12" || erro "não consegui mover $repo:main"
done
echo ">>> Publicado $sha12 em $backend, $web e $pacote (:main atualizada)."
