#!/usr/bin/env bash
# Testes de registrar-versao.sh, rollback.sh, deploy-hook.sh, montar-pacote.sh e sincronizar-env.sh com docker/curl simulados por stubs.
# Uso: infra/deploy/test.sh   (sai com 1 se algum cenário falhar)
set -Eeuo pipefail

AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
RAIZ=$(mktemp -d)
trap 'rm -rf "$RAIZ"' EXIT
mkdir -p "$RAIZ/bin"

# docker simulado: registra argumentos + variáveis relevantes; comportamento por STUB_*.
# Registry do GHCR simulado em $STUB_REGISTRY (linhas "ref digest"); `image ls` só devolve o repositório pedido (linhas "repo|data|tag").
cat > "$RAIZ/bin/docker" <<'STUB'
#!/usr/bin/env bash
echo "docker $* APP_VERSION=${APP_VERSION:-} SEG=${AUTH_JWT_SECRET:-}" >> "$STUB_LOG"
digest_de() { grep -F "$1 " "$STUB_REGISTRY" | tail -n1 | cut -d' ' -f2; }
case "$1" in
  login) cat > /dev/null; [ "$(grep -c '^docker login' "$STUB_LOG")" -gt "${STUB_LOGIN_FALHAS:-0}" ] || { echo "Error: denied" >&2; exit 1; }; exit 0 ;;
  push) if [ "$(grep -c '^docker push' "$STUB_LOG")" -le "${STUB_PUSH_FALHAS:-0}" ]; then echo "net/http: timeout" >&2; exit 1; fi
    echo "$2 sha256:$(printf '%s' "$2${STUB_BUILD:-1}" | sha256sum | cut -c1-64)" >> "$STUB_REGISTRY"; exit 0 ;;
  tag|build) exit 0 ;;
  buildx) case "$3" in
    inspect) [ -z "${STUB_INSPECT_ERRO:-}" ] || { echo "ERROR: $4: $STUB_INSPECT_ERRO" >&2; exit 1; }
      d=$(digest_de "$4"); [ -n "$d" ] || { echo "ERROR: $4: ${STUB_NF_MSG:-not found}" >&2; exit 1; }
      case " $* " in *" --format "*) echo "$d" ;; *) echo "Name: $4" ;; esac; exit 0 ;;
    create) [ -z "${STUB_CREATE_FALHA:-}" ] || { echo "create falhou" >&2; exit 1; }
      echo "$5 $(digest_de "$6")" >> "$STUB_REGISTRY"; exit 0 ;;
  esac ;;
esac
case "$1 $2" in
  "image inspect") case " ${STUB_MISSING:-} " in *" ${*: -1} "*) exit 1 ;; esac ;;
  "image ls") awk -F'|' -v r="${*: -1}" '$1 == r { print $2 "|" $3 }' "$STUB_IMAGES" ;;
  "image rm") [ -z "${STUB_RM_FAIL:-}" ] || exit 1 ;;
  "compose --project-name") case " $* " in
      *" exec "*) cat > "${STUB_STDIN:-/dev/null}"; [ -z "${STUB_EXEC_FAIL:-}" ] || exit 1 ;;
      *" config "*) [ -z "${STUB_CONFIG_FAIL:-}" ] || exit 1 ;;
      *" ps "*) # container parado (STUB_EXITED) só aparece com -a
        if [ -n "${STUB_RUNNING:-}" ] && { [ -z "${STUB_EXITED:-}" ] || [[ " $* " == *" -aq "* ]]; }; then echo cid123; echo cid456; fi ;;
      *) echo "STUB-DOCKER-COMPOSE"; [ -z "${STUB_UP_FAIL:-}" ] || exit 1 ;;
    esac ;;
  "inspect --format") [ -z "${STUB_RUNNING:-}" ] || echo "${STUB_IMG-controle-gastos-backend:$STUB_RUNNING}" ;;
esac
exit 0
STUB
cat > "$RAIZ/bin/curl" <<'STUB'
#!/usr/bin/env bash
echo "curl $*" >> "$STUB_LOG"
[ -z "${STUB_CURL_FAIL:-}" ]
STUB
cat > "$RAIZ/bin/git" <<'STUB'
#!/usr/bin/env bash
echo "git $*" >> "$STUB_LOG"
[ -z "${STUB_GIT_FALHA:-}" ] || exit 128
printf '%s\trefs/heads/main\n' "$STUB_TOPO"
STUB
# ssh simulado: EXECUTA a string remota (último argumento) num bash local, com o stdin recebido.
# STUB_SSH_FALHAS: as N primeiras chamadas expiram (255); STUB_SSH_PERMANENTE=<código>: falha do comando remoto; STUB_SSH_TRUNCA=<bytes>: o stream é cortado.
cat > "$RAIZ/bin/ssh" <<'STUB'
#!/usr/bin/env bash
echo "ssh $*" >> "$STUB_LOG"
n=$(grep -c '^ssh ' "$STUB_LOG")
if [ "$n" -le "${STUB_SSH_FALHAS:-0}" ]; then cat > /dev/null; echo "ssh: connect to host vps: Connection timed out" >&2; exit 255; fi
if [ -n "${STUB_SSH_PERMANENTE:-}" ]; then cat > /dev/null; echo "Permission denied (publickey)." >&2; exit "$STUB_SSH_PERMANENTE"; fi
if [ -n "${STUB_SSH_TRUNCA:-}" ]; then { head -c "$STUB_SSH_TRUNCA"; cat > /dev/null; } | bash -c "${*: -1}"; else bash -c "${*: -1}"; fi
STUB
chmod +x "$RAIZ/bin/"*
export DOCKER="$RAIZ/bin/docker" CURL="$RAIZ/bin/curl" HEALTH_TENTATIVAS=2 HEALTH_INTERVALO=0

PASSOU=0; FALHOU=0
ok()  { PASSOU=$((PASSOU + 1)); echo "  ok   $1"; }
bad() { FALHOU=$((FALHOU + 1)); echo "  FAIL $1"; }
# verifica <nome> <expressão shell>: passa se a expressão (avaliada com eval) retornar 0.
verifica() { local n=$1; if eval "$2"; then ok "$n"; else bad "$n"; fi; }

novo_cenario() {
  C=$(mktemp -d -p "$RAIZ"); export BASE_DIR="$C/srv" STUB_STDIN="$C/stdin" STUB_LOG="$C/log" STUB_REGISTRY="$C/registry" STUB_IMAGES="$C/imgs"
  mkdir -p "$BASE_DIR"; : > "$STUB_LOG"; : > "$STUB_IMAGES"; : > "$STUB_REGISTRY"
  unset STUB_EXITED STUB_RUNNING STUB_MISSING STUB_RM_FAIL STUB_UP_FAIL STUB_CURL_FAIL STUB_EXEC_FAIL STUB_CONFIG_FAIL STUB_SSH_FALHAS STUB_SSH_PERMANENTE STUB_SSH_TRUNCA STUB_LOGIN_FALHAS STUB_PUSH_FALHAS STUB_INSPECT_ERRO STUB_CREATE_FALHA STUB_IMG STUB_BUILD STUB_GIT_FALHA STUB_NF_MSG VAZIA SEM_FIM
}
roda() { RC=0; "$@" > "$C/out" 2>&1 || RC=$?; }
reg() { [ -z "${1:-}" ] || printf '%s\n' "$1" > "$BASE_DIR/.current"; [ -z "${2:-}" ] || printf '%s\n' "$2" > "$BASE_DIR/.previous"; }
lê() { cat "$BASE_DIR/$1" 2>/dev/null || echo "-"; }
saida() { grep -q -- "$1" "$C/out"; }
logou() { grep -q -- "$1" "$STUB_LOG"; }
sem_docker() { ! grep -q '^docker' "$STUB_LOG"; }
# Variáveis obrigatórias do runtime.env (mesma lista do hook e do rollback). VAZIA=<var> esvazia uma; SEM_FIM=1 omite a sentinela.
OBR="POSTGRES_DB POSTGRES_USER POSTGRES_PASSWORD AUTH_JWT_SECRET AUTH_ATTEMPT_HMAC_SECRET AUTH_TOTP_ENCRYPTION_KEY GMAIL_SMTP_USERNAME GMAIL_SMTP_APP_PASSWORD PUBLIC_APP_URL AUTH_ALLOWED_ORIGINS NEXT_PUBLIC_API_URL AUTH_COOKIE_SECURE AUTH_COOKIE_NAME"
valor() { case "$1" in AUTH_JWT_SECRET) echo segredo-xyz ;; POSTGRES_DB|POSTGRES_USER) echo controle_gastos ;; *) echo "valor-$1" ;; esac; }
env_runtime() {
  local v val
  : > "$BASE_DIR/runtime.env"
  for v in $OBR; do val=$(valor "$v"); [ "$v" != "${VAZIA:-}" ] || val=; printf 'export %s=%s\n' "$v" "$val" >> "$BASE_DIR/runtime.env"; done
  [ -n "${SEM_FIM:-}" ] || echo "# fim" >> "$BASE_DIR/runtime.env"
  chmod 600 "$BASE_DIR/runtime.env"; echo "name: x" > "$BASE_DIR/compose.yaml"
}
# imagens(<tags novas->antigas>): linhas "repo|data|tag" para os dois serviços (a data decresce)
imagens() { local d=28 r; for t in "$@"; do for r in controle-gastos-backend controle-gastos-web; do echo "$r|2026-12-$d 10:00:00 -0300 -03|$t" >> "$STUB_IMAGES"; done; d=$((d - 1)); done; }
A=aaaaaaaaaaaa; B=bbbbbbbbbbbb; Cc=cccccccccccc

echo "== registrar-versao.sh =="
novo_cenario; reg $A; roda "$AQUI/registrar-versao.sh" $B
verifica "feliz: .previous=aaa .current=bbb, sem .tmp" 'test "$(lê .previous)" = $A -a "$(lê .current)" = $B -a "$RC" = 0 -a -z "$(ls "$BASE_DIR" | grep tmp || true)"'

novo_cenario; roda "$AQUI/registrar-versao.sh" $B
verifica "anomalia: primeiro deploy -> .current=bbb e sem .previous" 'test "$RC" = 0 -a "$(lê .current)" = $B -a ! -e "$BASE_DIR/.previous"'

novo_cenario; reg $B $A; roda "$AQUI/registrar-versao.sh" $B
verifica "anomalia: mesmo commit reimplantado mantém .previous" 'test "$(lê .previous)" = $A -a "$(lê .current)" = $B'

novo_cenario; reg $A; imagens 050505050505 040404040404 030303030303 020202020202 010101010101; for r in controle-gastos-backend controle-gastos-web; do echo "$r|2026-01-01 10:00:00 -0300 -03|latest" >> "$STUB_IMAGES"; done
roda "$AQUI/registrar-versao.sh" $B
verifica "retenção: sai a mais antiga nos dois serviços" 'logou '\''image rm controle-gastos-backend:010101010101'\'' -a "$(grep -c '\''image rm .*010101010101'\'' "$STUB_LOG")" = 2'
verifica "retenção: não remove as 3 mais novas nem latest" 'test "$(grep -c '\''image rm'\'' "$STUB_LOG")" = 4'
verifica "retenção: 5 tags -> remove t2 e t1 (as duas mais velhas)" 'logou '\''image rm controle-gastos-web:020202020202'\'''

novo_cenario; reg 050505050505 010101010101; imagens 050505050505 040404040404 030303030303 020202020202 010101010101
roda "$AQUI/registrar-versao.sh" 050505050505
verifica "retenção: versão anterior antiga (t1) é preservada" 'test "$(grep -c '\''image rm'\'' "$STUB_LOG")" = 2 && ! logou '\''image rm .*010101010101'\'''

novo_cenario; reg $A; imagens 040404040404 030303030303 020202020202 010101010101; STUB_RM_FAIL=1 roda "$AQUI/registrar-versao.sh" $B
verifica "anomalia: falha ao remover imagem só avisa, registro feito" 'test "$RC" = 0 -a "$(lê .current)" = $B && saida AVISO'

# Imagens de outros repositórios (ghcr.io/..., outros projetos) com tags de 12 hex mais velhas que tudo: nunca podem ser removidas.
novo_cenario; reg $A; imagens 050505050505 040404040404 030303030303 020202020202 010101010101
for t in 0a0a0a0a0a0a 0b0b0b0b0b0b 0c0c0c0c0c0c 0d0d0d0d0d0d 0e0e0e0e0e0e; do
  for r in ghcr.io/arthur-markowicz/controle-gastos-backend ghcr.io/arthur-markowicz/controle-gastos-web controle-rotina-backend ghcr.io/outro/controle-gastos-backend; do
    echo "$r|2025-01-01 10:00:00 -0300 -03|$t" >> "$STUB_IMAGES"; done; done
roda "$AQUI/registrar-versao.sh" $B
verifica "retenção com ruído: só remove controle-gastos-{backend,web} locais (4 remoções)" 'test "$RC" = 0 -a "$(grep -c "image rm" "$STUB_LOG")" = 4 && ! logou "image rm .*ghcr.io" && ! logou "image rm controle-rotina" && ! logou "image rm .*outro"'
verifica "retenção com ruído: image ls é sempre pedido com o repositório exato" 'logou "image ls .* controle-gastos-backend APP" && logou "image ls .* controle-gastos-web APP" && test "$(grep -c "image ls" "$STUB_LOG")" = 2'
novo_cenario; reg $A; imagens 040404040404 030303030303 020202020202
for r in controle-gastos-backend controle-gastos-web; do echo "$r|2026-01-01 10:00:00 -0300 -03|latest" >> "$STUB_IMAGES"; echo "$r|2026-01-01 10:00:00 -0300 -03|<none>" >> "$STUB_IMAGES"; done
roda "$AQUI/registrar-versao.sh" $B
verifica "retenção: latest e <none> nunca contam nem são removidas" 'test "$RC" = 0 && ! logou "image rm"'
novo_cenario; reg $A; roda "$AQUI/registrar-versao.sh" $B
verifica "retenção: sem nenhuma imagem local não falha e registra" 'test "$RC" = 0 -a "$(lê .current)" = $B && ! logou "image rm"'

for ruim in "" abc ABCDEF123456 "zzzzzzzzzzzz" "aaaaaaaaaaaaa"; do
  novo_cenario; reg $A; roda "$AQUI/registrar-versao.sh" "$ruim"
  verifica "erro: sha inválido '$ruim' -> exit 2, 'uso', nada alterado" 'test "$RC" = 2 -a "$(lê .current)" = $A && saida uso && sem_docker'
done
novo_cenario; roda "$AQUI/registrar-versao.sh"
verifica "erro: sem argumento -> exit 2 e mensagem de uso" 'test "$RC" = 2 && saida "uso:"'

echo "== rollback.sh =="
novo_cenario; reg $B $A; env_runtime; roda "$AQUI/rollback.sh"
verifica "feliz: exit 0, .current=aaa .previous=bbb" 'test "$RC" = 0 -a "$(lê .current)" = $A -a "$(lê .previous)" = $B'
verifica "feliz: compose up com APP_VERSION=aaa em backend e web" 'logou "up .* backend web APP_VERSION=$A"'
verifica "feliz: health checks do backend e web" 'logou '\''curl .*8083/actuator/health/readiness'\'' && logou '\''curl .*3000/'\'''
verifica "feliz: aviso Flyway sai antes de qualquer chamada docker" 'test "$(grep -n Flyway "$C/out" | head -1 | cut -d: -f1)" -lt "$(grep -n STUB-DOCKER-COMPOSE "$C/out" | head -1 | cut -d: -f1)"'
verifica "segurança: segredo do runtime.env chega ao compose mas não vaza na saída" 'logou '\''SEG=segredo-xyz'\'' && ! saida segredo-xyz'

novo_cenario; reg $B $A; env_runtime; roda "$AQUI/rollback.sh" $Cc
verifica "versão informada: ccc em uso, .previous=bbb" 'test "$RC" = 0 -a "$(lê .current)" = $Cc -a "$(lê .previous)" = $B && logou "APP_VERSION=$Cc"'

novo_cenario; reg $B; env_runtime; roda "$AQUI/rollback.sh"
verifica "erro: sem .previous -> exit 1, 'não há versão anterior', sem docker, arquivos iguais" 'test "$RC" = 1 -a "$(lê .current)" = $B && saida "não há versão anterior" && ! logou " up "'

novo_cenario; reg $B $A; env_runtime; STUB_MISSING="controle-gastos-web:$A" roda "$AQUI/rollback.sh"
verifica "erro: imagem ausente -> exit 1 nomeando a imagem, containers intocados" 'test "$RC" = 1 -a "$(lê .current)" = $B && saida "controle-gastos-web:$A" && ! logou " up "'

for ruim in abc AAAAAAAAAAAA "../../etc/passwd"; do
  novo_cenario; reg $B $A; env_runtime; roda "$AQUI/rollback.sh" "$ruim"
  verifica "erro: formato inválido '$ruim' -> exit 2, 'uso', sem docker" 'test "$RC" = 2 && saida uso && sem_docker'
done
novo_cenario; reg $B $A; roda "$AQUI/rollback.sh" $A $Cc
verifica "erro: argumentos demais -> exit 2" 'test "$RC" = 2 && sem_docker'

novo_cenario; reg $B $A; env_runtime; STUB_CURL_FAIL=1 roda "$AQUI/rollback.sh"
verifica "erro: health falha -> exit 1, mensagem e registro inalterado" 'test "$RC" = 1 -a "$(lê .current)" = $B -a "$(lê .previous)" = $A && saida "não respondeu"'

novo_cenario; reg $B $A; env_runtime; STUB_UP_FAIL=1 roda "$AQUI/rollback.sh"
verifica "erro: compose up falha -> exit 1 e registro inalterado" 'test "$RC" = 1 -a "$(lê .current)" = $B -a "$(lê .previous)" = $A && saida "compose up falhou"'

novo_cenario; reg $B $A; roda "$AQUI/rollback.sh"
verifica "erro: sem runtime.env -> exit 1, sem compose" 'test "$RC" = 1 && saida "runtime.env" && ! logou " up "'

novo_cenario; reg $B $A; env_runtime; roda "$AQUI/rollback.sh" $B
verifica "anomalia: versão já em uso -> exit 1 sem recriar" 'test "$RC" = 1 && saida "já é a em uso" && ! logou " up "'

novo_cenario; reg $B $A; env_runtime; "$AQUI/rollback.sh" >/dev/null 2>&1; "$AQUI/rollback.sh" >/dev/null 2>&1
verifica "anomalia: rollback duas vezes alterna (roll-forward)" 'test "$(lê .current)" = $B -a "$(lê .previous)" = $A'

novo_cenario; reg $A $Cc; env_runtime; STUB_RUNNING=$B roda "$AQUI/rollback.sh"
verifica "deploy falho (rodando bbb, .current aaa): sem argumento volta para .current e avisa" 'test "$RC" = 0 -a "$(lê .current)" = $A -a "$(lê .previous)" = $B && logou "APP_VERSION=$A" && saida AVISO'

novo_cenario; reg $A $Cc; env_runtime; STUB_RUNNING=$B roda "$AQUI/rollback.sh" $A
verifica "deploy falho: rollback explícito para .current funciona (não é 'já em uso')" 'test "$RC" = 0 -a "$(lê .current)" = $A -a "$(lê .previous)" = $B'

novo_cenario; reg $A $Cc; env_runtime; STUB_RUNNING=$B roda "$AQUI/rollback.sh" $B
verifica "deploy falho: alvo igual ao que está rodando -> exit 1 sem recriar" 'test "$RC" = 1 && saida "já é a em uso" && ! logou " up "'

novo_cenario; reg $B $A; env_runtime; STUB_RUNNING=$B roda "$AQUI/rollback.sh"
verifica "consistente (rodando = .current): usa .previous, sem aviso de divergência" 'test "$RC" = 0 -a "$(lê .current)" = $A && ! saida AVISO'

novo_cenario; reg $A $Cc; env_runtime; STUB_RUNNING=$B STUB_EXITED=1 roda "$AQUI/rollback.sh"
verifica "deploy falho com backend exited: sem argumento volta para .current e avisa" 'test "$RC" = 0 -a "$(lê .current)" = $A -a "$(lê .previous)" = $B && logou "APP_VERSION=$A" && saida AVISO'


novo_cenario; reg $B $A; SEM_FIM=1 env_runtime; roda "$AQUI/rollback.sh"
verifica "runtime.env truncado (sem '# fim'): recusa, nomeia a sentinela, sem compose e registro intacto" 'test "$RC" = 1 && saida "sentinela" && ! logou " up " && test "$(lê .current)" = $B -a "$(lê .previous)" = $A'
for v in AUTH_JWT_SECRET AUTH_TOTP_ENCRYPTION_KEY POSTGRES_PASSWORD; do
  novo_cenario; reg $B $A; VAZIA=$v env_runtime; roda "$AQUI/rollback.sh"
  verifica "runtime.env com $v vazio: recusa nomeando a variável, sem compose" 'test "$RC" = 1 && saida "$v vazio" && ! logou " up " && test "$(lê .current)" = $B'
done
novo_cenario; reg $A $Cc; env_runtime; STUB_RUNNING=latest roda "$AQUI/rollback.sh"
verifica "convivência: containers em latest e sem sha -> recusa com mensagem clara, sem compose, registro intacto" 'test "$RC" = 1 && saida "latest" && saida "rollback.sh <sha>" && ! logou " up " && test "$(lê .current)" = $A -a "$(lê .previous)" = $Cc'
novo_cenario; reg $A $Cc; env_runtime; STUB_RUNNING=x STUB_IMG= roda "$AQUI/rollback.sh"
verifica "imagem em execução ilegível -> recusa dizendo 'desconhecida'" 'test "$RC" = 1 && saida desconhecida && ! logou " up "'
novo_cenario; reg $A $Cc; env_runtime; STUB_RUNNING=latest roda "$AQUI/rollback.sh" $Cc
verifica "convivência: containers em latest com sha explícito -> rollback executado" 'test "$RC" = 0 && logou "APP_VERSION=$Cc" && test "$(lê .current)" = $Cc'
novo_cenario; reg $A $Cc; env_runtime; roda "$AQUI/rollback.sh"
verifica "sem containers (primeira vez): usa .previous normalmente" 'test "$RC" = 0 && test "$(lê .current)" = $Cc'

echo "== deploy-hook.sh =="
SENHA='p@ss w"o\rd$HOME'"'"'!;&'
hook_env() { env_runtime; local v; for v in $OBR; do export "$v=$(valor "$v")"; done; export POSTGRES_PASSWORD="$SENHA"; [ -z "${VAZIA:-}" ] || export "$VAZIA="; }
hook_limpa() { unset $OBR; }
novo_cenario; hook_env; roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook feliz: exit 0, sobe só o postgres com APP_VERSION e usa exec" 'test "$RC" = 0 && logou "up .*postgres APP_VERSION=$A" && logou " exec "'
verifica "hook feliz: ALTER ROLE via \\gexec no stdin do psql" 'grep -q "ALTER ROLE %I WITH PASSWORD %L" "$STUB_STDIN" && grep -q "gexec" "$STUB_STDIN"'
verifica "hook segurança: senha não vai em argumento, saída nem stdin" '! logou "p@ss" && ! saida "p@ss" && ! grep -q "p@ss" "$STUB_STDIN"'
verifica "hook feliz: não toca em backend nem web" '! logou "backend web"'
novo_cenario; hook_env; roda "$AQUI/deploy-hook.sh" pre-up $A; roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook idempotente: segunda execução também exit 0" 'test "$RC" = 0'
novo_cenario; hook_env; unset POSTGRES_PASSWORD; roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook ausente: sem POSTGRES_PASSWORD -> exit 1 nomeando a variável, sem docker" 'test "$RC" = 1 && saida POSTGRES_PASSWORD && sem_docker'
novo_cenario; hook_env; SEM_FIM=1 env_runtime; roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook recusa runtime.env truncado (sem '# fim') -> exit 1, sem docker" 'test "$RC" = 1 && saida "# fim" && sem_docker'
novo_cenario; hook_env; rm "$BASE_DIR/runtime.env"; roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook recusa runtime.env ausente -> exit 1, sem docker" 'test "$RC" = 1 && saida runtime.env && sem_docker'
for v in AUTH_JWT_SECRET AUTH_ATTEMPT_HMAC_SECRET AUTH_TOTP_ENCRYPTION_KEY GMAIL_SMTP_APP_PASSWORD AUTH_COOKIE_SECURE; do
  novo_cenario; hook_env; VAZIA=$v hook_env; roda "$AQUI/deploy-hook.sh" pre-up $A
  verifica "hook recusa $v vazio -> exit 1 nomeando-a, sem docker" 'test "$RC" = 1 && saida "$v" && sem_docker'
done
hook_limpa; hook_env
novo_cenario; hook_env; POSTGRES_USER='a-b' roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook inválido: POSTGRES_USER com hífen -> exit 1 sem docker" 'test "$RC" = 1 && saida POSTGRES_USER && sem_docker'
novo_cenario; hook_env; roda "$AQUI/deploy-hook.sh" pre-up ABC
verifica "hook inválido: sha malformado -> exit 2 'uso' sem docker" 'test "$RC" = 2 && saida uso && sem_docker'
novo_cenario; hook_env; roda "$AQUI/deploy-hook.sh" pos-up $A
verifica "hook inválido: subcomando desconhecido -> exit 2" 'test "$RC" = 2 && sem_docker'
novo_cenario; hook_env; STUB_MISSING="controle-gastos-backend:$A" roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook falha: imagem ausente -> exit 1 nomeando-a, sem compose up" 'test "$RC" = 1 && saida "controle-gastos-backend:$A" && ! logou " up "'
novo_cenario; hook_env; STUB_UP_FAIL=1 roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook falha: compose up do postgres falha -> não-zero e sem exec" 'test "$RC" != 0 && ! logou " exec "'
novo_cenario; hook_env; STUB_EXEC_FAIL=1 roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook falha: psql falha -> não-zero" 'test "$RC" != 0'
novo_cenario; hook_env; STUB_CONFIG_FAIL=1 roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook falha: compose inválido -> exit 1, postgres não sobe" 'test "$RC" = 1 && ! logou " up "'
novo_cenario; hook_env; rm "$BASE_DIR/compose.yaml"; roda "$AQUI/deploy-hook.sh" pre-up $A
verifica "hook ausente: sem compose.yaml -> exit 1 sem docker" 'test "$RC" = 1 && saida compose.yaml && sem_docker'
hook_limpa

echo "== montar-pacote.sh =="
FULL="${A}0123456789abcdef0123456789ab"
HEX64=$(printf 'e%.0s' $(seq 64)); HEX64B=$(printf 'd%.0s' $(seq 64))
lock_ok() { printf 'backend=ghcr.io/dono/controle-gastos-backend@sha256:%s\nweb=ghcr.io/dono/controle-gastos-web@sha256:%s\n' "$HEX64" "$HEX64B" > "$C/lock"; }
fonte() { F="$C/fonte"; mkdir -p "$F/infra/deploy"; echo "name: x" > "$F/compose.yaml"; lock_ok
  for a in registrar-versao.sh rollback.sh deploy-hook.sh; do echo "#!/bin/sh" > "$F/infra/deploy/$a"; done; export ORIGEM="$F" GITHUB_SHA="$FULL" IMAGENS_LOCK="$C/lock"; }
novo_cenario; fonte; roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote feliz: exit 0 com os 7 arquivos na raiz e nada a mais" 'test "$RC" = 0 && for a in compose.yaml VERSION VERSION_FULL IMAGENS.lock registrar-versao.sh rollback.sh deploy-hook.sh; do test -f "$C/pacote/$a" || exit 1; done && test "$(ls "$C/pacote" | wc -l)" = 7'
verifica "pacote feliz: VERSION=sha12, VERSION_FULL=40 hex e scripts executáveis" 'test "$(cat "$C/pacote/VERSION")" = $A && test "$(cat "$C/pacote/VERSION_FULL")" = $FULL && test -x "$C/pacote/rollback.sh" && test -x "$C/pacote/deploy-hook.sh"'
verifica "pacote feliz: IMAGENS.lock idêntico ao informado (uma linha por serviço, por digest)" 'diff "$C/lock" "$C/pacote/IMAGENS.lock" && test "$(wc -l < "$C/pacote/IMAGENS.lock")" = 2'
verifica "pacote feliz: compose validado antes (config --quiet)" 'logou "config --quiet"'
novo_cenario; fonte; STUB_CONFIG_FAIL=1 roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote inválido: compose reprovado -> exit 1 e nada gerado" 'test "$RC" = 1 && test ! -e "$C/pacote"'
novo_cenario; fonte; roda "$AQUI/montar-pacote.sh" --validar
verifica "pacote --validar: compose válido -> exit 0 sem gerar nada" 'test "$RC" = 0 && logou "config --quiet" && ! ls "$C"/pacote* >/dev/null 2>&1'
novo_cenario; fonte; STUB_CONFIG_FAIL=1 roda "$AQUI/montar-pacote.sh" --validar
verifica "pacote --validar: compose inválido -> exit 1 'config --quiet'" 'test "$RC" = 1 && saida "config --quiet"'
novo_cenario; fonte; roda "$AQUI/montar-pacote.sh" ABC "$C/pacote"
verifica "pacote inválido: sha malformado -> exit 2 'uso', nada gerado" 'test "$RC" = 2 && saida uso && test ! -e "$C/pacote"'
novo_cenario; fonte; roda "$AQUI/montar-pacote.sh" $A
verifica "pacote inválido: sem destino -> exit 2" 'test "$RC" = 2 && saida uso'
novo_cenario; fonte; rm "$F/infra/deploy/deploy-hook.sh"; roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote ausente: sem deploy-hook.sh -> exit 1 nomeando o arquivo, nada gerado" 'test "$RC" = 1 && saida deploy-hook.sh && test ! -e "$C/pacote"'
novo_cenario; fonte; mkdir "$C/pacote"; echo lixo > "$C/pacote/velho"; roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote anomalia: destino já existente é recusado e preservado" 'test "$RC" = 1 && test -f "$C/pacote/velho"'
novo_cenario; fonte; "$AQUI/montar-pacote.sh" $A "$C/p1" >/dev/null; "$AQUI/montar-pacote.sh" $A "$C/p2" >/dev/null
verifica "pacote idempotente: mesmo sha gera conteúdo idêntico" 'diff -r "$C/p1" "$C/p2"'
novo_cenario; fonte; GITHUB_SHA="${FULL:0:39}" roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote inválido: GITHUB_SHA de 39 caracteres -> exit 1 e nada gerado" 'test "$RC" = 1 && saida GITHUB_SHA && test ! -e "$C/pacote"'
novo_cenario; fonte; GITHUB_SHA="bbbbbbbbbbbb${FULL:12}" roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote inválido: GITHUB_SHA que não começa com o sha12 -> exit 1" 'test "$RC" = 1 && saida "não corresponde" && test ! -e "$C/pacote"'
novo_cenario; fonte; unset IMAGENS_LOCK; roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote inválido: sem IMAGENS_LOCK -> exit 1 e nada gerado" 'test "$RC" = 1 && saida IMAGENS_LOCK && test ! -e "$C/pacote"'
novo_cenario; fonte; printf 'backend=ghcr.io/dono/controle-gastos-backend@sha256:%s\n' "$HEX64" > "$C/lock"; roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote inválido: lock sem a linha da web -> exit 1 e nada gerado" 'test "$RC" = 1 && saida "IMAGENS_LOCK inválido" && test ! -e "$C/pacote"'
novo_cenario; fonte; printf 'backend=ghcr.io/dono/controle-gastos-backend@sha256:%s\nweb=ghcr.io/dono/controle-gastos-web:main\n' "$HEX64" > "$C/lock"; roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote inválido: lock por tag (sem digest sha256) -> exit 1" 'test "$RC" = 1 && saida "IMAGENS_LOCK inválido" && test ! -e "$C/pacote"'
novo_cenario; fonte; printf 'backend=ghcr.io/dono/controle-gastos-backend@sha256:abc\nweb=ghcr.io/dono/controle-gastos-web@sha256:%s\n' "$HEX64" > "$C/lock"; roda "$AQUI/montar-pacote.sh" $A "$C/pacote"
verifica "pacote inválido: digest com menos de 64 hex -> exit 1" 'test "$RC" = 1 && saida "IMAGENS_LOCK inválido"'
unset ORIGEM GITHUB_SHA IMAGENS_LOCK

echo "== publicar-ghcr.sh =="
OWNER=Arthur-Markowicz; BE=ghcr.io/arthur-markowicz/controle-gastos-backend; WEBR=ghcr.io/arthur-markowicz/controle-gastos-web; PAC=ghcr.io/arthur-markowicz/controle-gastos-deploy
OUTRO=cccccccccccccccccccccccccccccccccccccccc
pubfonte() { fonte; unset ORIGEM GITHUB_SHA IMAGENS_LOCK; mkdir -p "$C/rt"; }
# pub [VAR=valor...]: roda o publicador com o ambiente do Actions; MONTAR usa a fonte falsa (ORIGEM) e o docker simulado.
pub() { roda env ORIGEM="$F" GITHUB_SHA="${SHA_X:-$FULL}" GITHUB_REPOSITORY=$OWNER/controle-gastos GITHUB_REPOSITORY_OWNER=$OWNER GHCR_USER=bot \
  GHCR_TOKEN="${TOKEN_X-tok-secreto-123}" RUNNER_TEMP="$C/rt" GIT="$RAIZ/bin/git" TENTATIVAS=3 PAUSA=0 STUB_TOPO="${TOPO-$FULL}" "$@" "$AQUI/publicar-ghcr.sh"; }
reg_tem() { grep -q "^$1 " "$STUB_REGISTRY"; }
dig() { grep "^$1 " "$STUB_REGISTRY" | tail -n1 | cut -d' ' -f2; }
nlinha() { grep -n -- "$1" "$STUB_LOG" | head -n1 | cut -d: -f1; }
novo_cenario; pubfonte; pub
verifica "publica feliz: exit 0 e os 3 :sha12 e 3 :main existem no registry, com dono em minúsculas" 'test "$RC" = 0 && for r in $BE $WEBR $PAC; do reg_tem "$r:$A" && reg_tem "$r:main" || exit 1; done && ! grep -q "Arthur" "$STUB_REGISTRY"'
verifica "publica feliz: :main aponta para o mesmo digest do :sha12" 'for r in $BE $WEBR $PAC; do test "$(dig "$r:main")" = "$(dig "$r:$A")" || exit 1; done'
verifica "publica ordem: sha12 backend < web < pacote < main backend < web < pacote (pacote por último)" 'a=$(nlinha "push $BE:$A"); b=$(nlinha "push $WEBR:$A"); c=$(nlinha "push $PAC:$A"); d=$(nlinha "create --tag $BE:main"); e=$(nlinha "create --tag $WEBR:main"); f=$(nlinha "create --tag $PAC:main"); test "$a" -lt "$b" -a "$b" -lt "$c" -a "$c" -lt "$d" -a "$d" -lt "$e" -a "$e" -lt "$f" && test "$(grep -c "create --tag" "$STUB_LOG")" = 3'
verifica "publica pacote: IMAGENS.lock gerado depois do push, com os digests publicados, e VERSION_FULL" 'test "$(cat "$C/rt/pacote/IMAGENS.lock")" = "backend=$BE@$(dig "$BE:$A")
web=$WEBR@$(dig "$WEBR:$A")" && test "$(cat "$C/rt/pacote/VERSION_FULL")" = $FULL'
verifica "publica segurança: token só no stdin do login, nunca em argumento, log ou saída" '! logou tok-secreto && ! saida tok-secreto && logou "login ghcr.io --username bot --password-stdin"'
verifica "publica: mascara o header básico e faz logout ao sair" 'saida "::add-mask::" && logou "^docker logout ghcr.io"'
verifica "publica: compose validado antes do login" 'test "$(nlinha "config --quiet")" -lt "$(nlinha "docker login")"'

novo_cenario; pubfonte; pub STUB_LOGIN_FALHAS=2
verifica "login repetido: duas falhas e sucesso na terceira -> exit 0 com 3 logins" 'test "$RC" = 0 && test "$(grep -c "^docker login" "$STUB_LOG")" = 3'
novo_cenario; pubfonte; pub STUB_LOGIN_FALHAS=99
verifica "login falha sempre: exit 1, aviso explícito, nenhum push" 'test "$RC" = 1 && test "$(grep -c "^docker login" "$STUB_LOG")" = 3 && saida "::warning::publicação no GHCR falhou; produção segue" && ! logou "^docker push" && saida "login no GHCR falhou"'
novo_cenario; pubfonte; pub STUB_PUSH_FALHAS=2
verifica "push repetido: duas falhas e sucesso -> exit 0 e :main publicada" 'test "$RC" = 0 && test "$(grep -c "^docker push $BE:$A" "$STUB_LOG")" = 3 && reg_tem "$PAC:main"'
novo_cenario; pubfonte; pub STUB_PUSH_FALHAS=99
verifica "push falha sempre: exit 1, aviso, nenhuma tag :main criada" 'test "$RC" = 1 && saida "::warning::publicação no GHCR falhou" && ! logou "create --tag" && ! reg_tem "$BE:main"'
# `imagetools inspect`: estes textos significam "não existe" (confirmar no primeiro run real); os demais abortam.
for m in "manifest unknown" MANIFEST_UNKNOWN "name unknown" NAME_UNKNOWN "not found" "no such manifest"; do
  novo_cenario; pubfonte; pub "STUB_NF_MSG=$m"
  verifica "inspect '$m' = inexistente: publica normalmente (exit 0, :main criada)" 'test "$RC" = 0 && reg_tem "$BE:$A" && reg_tem "$BE:main"'
done
for m in "denied: requested access" "unauthorized: authentication required" "forbidden" "net/http: timeout" "connection refused"; do
  novo_cenario; pubfonte; pub "STUB_INSPECT_ERRO=$m"
  verifica "inspect '$m' = erro: aborta sem push nem :main" 'test "$RC" = 1 && saida "não foi possível consultar" && ! logou "^docker push" && ! logou "create --tag" && saida "::warning::"'
done
novo_cenario; pubfonte; pub STUB_CREATE_FALHA=1
verifica "mover :main falha: exit 1 com aviso; :sha12 já publicados ficam" 'test "$RC" = 1 && saida "::warning::" && reg_tem "$PAC:$A" && ! reg_tem "$PAC:main"'

# rerun do mesmo commit: :sha12 já publicados (digest antigo) nunca são sobrescritos com outro digest
novo_cenario; pubfonte; pub STUB_BUILD=1; D_BE=$(dig "$BE:$A"); D_PAC=$(dig "$PAC:$A"); : > "$STUB_LOG"; mkdir "$C/rt2"
pub STUB_BUILD=2 RUNNER_TEMP="$C/rt2"
verifica "rerun do mesmo commit: nenhum push, :sha12 mantidos com o digest original" 'test "$RC" = 0 && ! logou "^docker push" && test "$(dig "$BE:$A")" = "$D_BE" && test "$(dig "$PAC:$A")" = "$D_PAC" && saida "já publicad"'
verifica "rerun do mesmo commit: :main e IMAGENS.lock usam o digest original" 'test "$(dig "$BE:main")" = "$D_BE" && grep -q "$D_BE" "$C/rt2/pacote/IMAGENS.lock"'

# rerun de commit antigo: :main não volta
novo_cenario; pubfonte; pub STUB_TOPO=$OUTRO
verifica "commit que não é o topo da main: só :sha12, :main não é movida, aviso" 'test "$RC" = 0 && reg_tem "$BE:$A" && reg_tem "$PAC:$A" && ! logou "create --tag" && ! reg_tem "$BE:main" && saida "não é o topo"'
novo_cenario; pubfonte; pub STUB_GIT_FALHA=1
verifica "ls-remote falha 3x: exit 1 com mensagem clara, :main não é movida, :sha12 já publicado" 'test "$RC" = 1 && test "$(grep -c "^git ls-remote" "$STUB_LOG")" = 3 && saida "consulta à main de origin falhou" && ! saida "não é o topo" && ! logou "create --tag" && ! reg_tem "$BE:main" && reg_tem "$BE:$A" && saida "::warning::publicação no GHCR falhou"'
verifica "ls-remote: consulta a main de origin sem token na linha de comando" 'logou "ls-remote https://github.com/$OWNER/controle-gastos.git refs/heads/main" && ! logou tok-secreto'

# entradas inválidas
novo_cenario; pubfonte; pub GITHUB_SHA=abc123
verifica "GITHUB_SHA curto -> exit 1 sem docker" 'test "$RC" = 1 && saida GITHUB_SHA && sem_docker'
novo_cenario; pubfonte; pub GHCR_TOKEN=
verifica "sem GHCR_TOKEN -> exit 1 nomeando-o, sem docker" 'test "$RC" = 1 && saida GHCR_TOKEN && sem_docker'
novo_cenario; pubfonte; pub STUB_CONFIG_FAIL=1
verifica "compose inválido: exit 1 antes de login e push, com aviso" 'test "$RC" = 1 && ! logou "^docker login" && ! logou "^docker push" && saida "::warning::"'

echo "== sincronizar-env.sh =="
JWT=0123456789abcdef0123456789abcdef
RT() { echo "$BASE_DIR/runtime.env"; }
senv() { env -i PATH="$PATH" SSH_BIN="$RAIZ/bin/ssh" SSH_PAUSA=0 SSH_TENTATIVAS=3 BASE_DIR="$BASE_DIR" STUB_LOG="$STUB_LOG" \
  STUB_SSH_FALHAS="${STUB_SSH_FALHAS:-0}" STUB_SSH_PERMANENTE="${STUB_SSH_PERMANENTE:-}" STUB_SSH_TRUNCA="${STUB_SSH_TRUNCA:-}" \
  DEPLOY_HOST=vps.exemplo.com DEPLOY_PORT=22 DEPLOY_USER=deploy \
  PUBLIC_APP_URL="${URL_X:-https://gastos.exemplo.com}" POSTGRES_DB="${DB_X:-controle_gastos}" POSTGRES_USER=controle_gastos \
  POSTGRES_PASSWORD="${PW-senha-segura}" AUTH_JWT_SECRET="${JWT_X:-$JWT}" AUTH_ATTEMPT_HMAC_SECRET="${HMAC_X:-$JWT}" \
  AUTH_TOTP_ENCRYPTION_KEY=chave-totp GMAIL_SMTP_USERNAME=a@b.c GMAIL_SMTP_APP_PASSWORD=app-pass \
  INVESTMENTS_QUOTES_BRAPI_TOKEN="${BRAPI_X:-}" "$@"; }
novo_cenario; roda senv "$AQUI/sincronizar-env.sh"
verifica "env feliz: exit 0, uma chamada ssh e runtime.env gravado de verdade pela string remota" 'test "$RC" = 0 && test "$(grep -c "^ssh " "$STUB_LOG")" = 1 && test -f "$(RT)"'
verifica "env feliz: arquivo 0600, sentinela '# fim' na última linha e sem .new restante" 'test "$(stat -c %a "$(RT)")" = 600 && test "$(tail -n1 "$(RT)")" = "# fim" && test ! -e "$BASE_DIR/runtime.env.new"'
verifica "env feliz: ssh com BatchMode, ConnectTimeout, ConnectionAttempts e ServerAlive*" 'logou "BatchMode=yes" && logou "ConnectTimeout=" && logou "ConnectionAttempts=" && logou "ServerAliveInterval=" && logou "ServerAliveCountMax="'
verifica "env feliz: conteúdo com origem derivada e as constantes do arquivo único" 'grep -q "^export AUTH_ALLOWED_ORIGINS=https://gastos.exemplo.com$" "$(RT)" && grep -q "^export NEXT_PUBLIC_API_URL=https://gastos.exemplo.com$" "$(RT)" && while IFS= read -r l; do grep -qx "export $l" "$(RT)" || exit 1; done < "$AQUI/constantes-producao.env"'
verifica "env feliz: sem APP_VERSION no arquivo" '! grep -q APP_VERSION "$(RT)"'
verifica "env segurança: segredos não vão em argumento nem na saída" '! logou "senha-segura" && ! saida "senha-segura" && ! saida "$JWT" && ! logou "$JWT"'
verifica "env integração: o arquivo gravado é aceito pelo deploy-hook (sentinela e obrigatórias)" 'RC2=0; ( set -a; . "$(RT)"; set +a; echo "name: x" > "$BASE_DIR/compose.yaml"; "$AQUI/deploy-hook.sh" pre-up $A ) > "$C/out2" 2>&1 || RC2=$?; test "$RC2" = 0'
novo_cenario; echo ANTIGO > "$BASE_DIR/runtime.env"; echo LIXO > "$BASE_DIR/runtime.env.new"; chmod 644 "$BASE_DIR/runtime.env.new"; roda senv "$AQUI/sincronizar-env.sh"
verifica "env anomalia: .new velho é descartado e o arquivo novo substitui o antigo com 0600" 'test "$RC" = 0 && ! grep -q "LIXO\|ANTIGO" "$(RT)" && test "$(stat -c %a "$(RT)")" = 600 && test ! -e "$BASE_DIR/runtime.env.new"'
novo_cenario; echo ANTIGO > "$BASE_DIR/runtime.env"; STUB_SSH_TRUNCA=300 roda senv "$AQUI/sincronizar-env.sh"
verifica "env stream truncado: exit 1, runtime.env antigo intacto (sem defaults de teste) e sem .new" 'test "$RC" = 1 && test "$(cat "$(RT)")" = ANTIGO && test ! -e "$BASE_DIR/runtime.env.new" && saida truncado'
verifica "env stream truncado: erro do remoto não é repetido como falha de rede (1 chamada)" 'test "$(grep -c "^ssh " "$STUB_LOG")" = 1 && saida "exit 1"'
novo_cenario; rmdir "$BASE_DIR"; roda senv "$AQUI/sincronizar-env.sh"
verifica "env cd falha (diretório inexistente): exit 1, sem repetir e nada criado" 'test "$RC" = 1 && test "$(grep -c "^ssh " "$STUB_LOG")" = 1 && test ! -e "$BASE_DIR"'
novo_cenario; STUB_SSH_PERMANENTE=1 roda senv "$AQUI/sincronizar-env.sh"
verifica "env erro permanente (exit 1): não repete e mostra a causa real" 'test "$RC" = 1 && test "$(grep -c "^ssh " "$STUB_LOG")" = 1 && saida "Permission denied" && saida "exit 1"'
novo_cenario; STUB_SSH_FALHAS=2 roda senv "$AQUI/sincronizar-env.sh"
verifica "ssh 255 repetido: duas falhas e sucesso na terceira -> exit 0 com 3 chamadas e arquivo gravado" 'test "$RC" = 0 && test "$(grep -c "^ssh " "$STUB_LOG")" = 3 && test "$(tail -n1 "$(RT)")" = "# fim" && saida "Connection timed out"'
novo_cenario; STUB_SSH_FALHAS=99 roda senv "$AQUI/sincronizar-env.sh"
verifica "ssh 255 sempre: exit 1 após 3 tentativas e nenhum arquivo criado" 'test "$RC" = 1 && test "$(grep -c "^ssh " "$STUB_LOG")" = 3 && saida "tentativas" && test ! -e "$(RT)"'
verifica "ssh 255 sempre: mensagem final diz o que conferir" 'saida "não foi alterado" && saida DEPLOY_PORT && saida DEPLOY_HOST && saida firewall'
novo_cenario; PW="$SENHA" roda senv "$AQUI/sincronizar-env.sh"
verifica "env: senha com caracteres especiais sobrevive ao source" 'test "$RC" = 0 && test "$(bash -c ". \"$(RT)\"; printf %s \"\$POSTGRES_PASSWORD\"")" = "$SENHA"'
novo_cenario; BRAPI_X= roda senv "$AQUI/sincronizar-env.sh"
verifica "env opcional: token da brapi vazio é aceito" 'test "$RC" = 0 && grep -q "^export INVESTMENTS_QUOTES_BRAPI_TOKEN=" "$(RT)"'
novo_cenario; BRAPI_X=$'a\nb' roda senv "$AQUI/sincronizar-env.sh"
verifica "env inválido: quebra de linha -> exit 1 e ssh nunca chamado" 'test "$RC" = 1 && saida "quebra de linha" && ! logou "^ssh"'
novo_cenario; URL_X=http://gastos.exemplo.com roda senv "$AQUI/sincronizar-env.sh"
verifica "env inválido: PUBLIC_APP_URL sem https -> exit 1 sem ssh" 'test "$RC" = 1 && saida https && ! logou "^ssh"'
novo_cenario; URL_X=https://gastos.exemplo.com:8443 roda senv "$AQUI/sincronizar-env.sh"
verifica "env inválido: PUBLIC_APP_URL com porta -> exit 1 sem ssh" 'test "$RC" = 1 && saida PUBLIC_APP_URL && ! logou "^ssh"'
novo_cenario; DB_X=a-b roda senv "$AQUI/sincronizar-env.sh"
verifica "env inválido: POSTGRES_DB com hífen -> exit 1 sem ssh" 'test "$RC" = 1 && saida POSTGRES_DB && ! logou "^ssh"'
novo_cenario; JWT_X=curto roda senv "$AQUI/sincronizar-env.sh"
verifica "env inválido: JWT com menos de 32 caracteres -> exit 1 sem ssh" 'test "$RC" = 1 && saida AUTH_JWT_SECRET && ! logou "^ssh"'
novo_cenario; HMAC_X=curto roda senv "$AQUI/sincronizar-env.sh"
verifica "env inválido: HMAC com menos de 32 caracteres -> exit 1 sem ssh" 'test "$RC" = 1 && saida AUTH_ATTEMPT_HMAC_SECRET && ! logou "^ssh"'
novo_cenario; PW= roda senv "$AQUI/sincronizar-env.sh"
verifica "env ausente: POSTGRES_PASSWORD vazio -> exit 1 nomeando a variável, sem ssh" 'test "$RC" = 1 && saida POSTGRES_PASSWORD && ! logou "^ssh"'
novo_cenario; roda env -i PATH="$PATH" SSH_BIN="$RAIZ/bin/ssh" DEPLOY_HOST=h DEPLOY_PORT=22 DEPLOY_USER=deploy STUB_LOG="$STUB_LOG" "$AQUI/sincronizar-env.sh"
verifica "env ausente: nenhuma variável de produção -> exit 1 sem ssh" 'test "$RC" = 1 && ! logou "^ssh"'
novo_cenario; roda senv DEPLOY_USER=root "$AQUI/sincronizar-env.sh"
verifica "env inválido: DEPLOY_USER diferente de deploy -> exit 1 sem ssh" 'test "$RC" = 1 && saida DEPLOY_USER && ! logou "^ssh"'
verifica "listas obrigatórias: hook e rollback exigem as mesmas variáveis do runtime.env" 'for v in $OBR; do grep -q "$v" "$AQUI/deploy-hook.sh" && grep -q "$v" "$AQUI/rollback.sh" || exit 1; done'

echo; echo "passou=$PASSOU falhou=$FALHOU"
[ "$FALHOU" -eq 0 ]
