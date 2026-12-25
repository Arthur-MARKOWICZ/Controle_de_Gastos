#!/usr/bin/env bash
# Testes de backup.sh e restore.sh com docker/age/rclone (e pg_dump/pg_restore/psql) falsos. Não toca rede, Docker nem /etc.
# Uso: infra/backup/test.sh   (sai com 1 se algum cenário falhar)
#
# CONTRATO para quem implementa. Os scripts são executáveis, chamam docker/age/rclone pelo PATH (sem caminho absoluto,
# sem redefinir PATH), não leem arquivos em /etc por conta própria e criam temporários só com mktemp (respeitando TMPDIR).
#
# backup.sh (sem argumentos; no systemd as variáveis vêm de EnvironmentFile=)
#   BACKUP_RECIPIENT    chave pública age (obrigatória)
#   BACKUP_REMOTE       pasta de destino do rclone, ex. gdrive:controle-gastos-backup (obrigatória)
#   BACKUP_METRICS_DIR  diretório do coletor textfile (obrigatória; já existe)
#   RCLONE_CONFIG       variável nativa do rclone; o script não a lê
#   Banco: container achado por `docker ps` com os labels com.docker.compose.project=controle-gastos e
#     com.docker.compose.service=postgres; `docker exec` roda `pg_dump -Fc` com POSTGRES_USER/POSTGRES_DB do container.
#   Cifra: `pg_dump | age -r "$BACKUP_RECIPIENT"` para temporário 0600 (o claro nunca vai a disco).
#   Nome no destino: controle-gastos-AAAAMMDDTHHMMSSZ.dump.age (UTC).
#   rclone (posicionais logo após o subcomando, flags depois):
#     rclone copyto <arquivo> $BACKUP_REMOTE/<nome>          (ou `copy <arquivo|dir> $BACKUP_REMOTE`)
#     rclone check <arquivo|dir local> $BACKUP_REMOTE ... --one-way
#     rclone delete $BACKUP_REMOTE --min-age 492h --drive-use-trash=false --max-depth 1
#       --include 'controle-gastos-*.dump.age'   (só depois do check; 492h = 20d12h, para que com a poda semanal
#       nenhuma cópia passe de 28 dias; em horas porque o rclone 1.60 do apt recusa "20d12h")
#   Métricas em $BACKUP_METRICS_DIR/controle_gastos_backup.prom (modo 0644, escrita atômica):
#     controle_gastos_backup_last_run_success 1|0
#     controle_gastos_backup_last_success_timestamp_seconds <epoch>   (na falha mantém o anterior; sem anterior, omite)
#   Qualquer falha (inclusive variável ausente com BACKUP_METRICS_DIR definido, e falha na poda): exit != 0 e métrica 0.
#
# restore.sh <arquivo.dump.age> <arquivo-da-chave-privada> [container-destino]
#   container-destino: omitido, usa controle-gastos-restore e, se não existir, cria de postgres:18-alpine sem publicar
#     portas. Informado, tem de existir (senão erro, sem criar nada) e é usado como está. Fica de pé ao final (para conferir a versão do schema).
#   Antes de restaurar: `psql -tAc` com um select count(*) das tabelas de usuário; diferente de 0, ou erro, recusa.
#   Restaura com `age -d -i <chave> <arquivo> | docker exec -i <container> ... pg_restore --exit-on-error`.
#   Atenção (o falso não pega): o dono das tabelas de produção pode não existir no destino (use --no-owner), e
#   o postgres:18-alpine sobe um servidor temporário na inicialização (espere com pg_isready -h 127.0.0.1).
#
# systemd: infra/backup/controle-gastos-backup.timer com OnCalendar semanal e Persistent=true.
set -Eeuo pipefail
umask 022

AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
RAIZ=$(mktemp -d)
trap 'rm -rf "$RAIZ"' EXIT
mkdir -p "$RAIZ/bin" "$RAIZ/container"

cat > "$RAIZ/bin/docker" <<'STUB'
#!/usr/bin/env bash
echo "docker $*" >> "$STUB_LOG"
[ "$1" != container ] || shift
case "$1" in
  ps) case " $* " in
      *com.docker.compose.*) [[ "$*" == *com.docker.compose.project=controle-gastos* && "$*" == *com.docker.compose.service=postgres* && -z "${STUB_SEM_CONTAINER:-}" ]] && echo cid-pg ;;
      *) [ ! -e "$STUB_EXISTE" ] || echo cid-restore ;;
    esac; exit 0 ;;
  inspect) [ -e "$STUB_EXISTE" ] || exit 1; case "$*" in *Running*) echo true ;; *) echo '[{}]' ;; esac ;;
  run) : > "$STUB_EXISTE"; echo cid-restore ;;
  start|stop|rm|pull|image|logs) exit 0 ;;
  exec) shift
    while [[ "${1:-}" == -* ]]; do case "$1" in -e|--env|-u|--user|-w|--workdir) shift 2 ;; *) shift ;; esac; done
    shift # container
    PATH="$STUB_CONTAINER:$PATH" POSTGRES_USER=usuario_do_container POSTGRES_DB=banco_do_container exec "$@" ;;
  *) echo "docker falso: subcomando não suportado: $1" >&2; exit 64 ;;
esac
STUB

cat > "$RAIZ/container/pg_dump" <<'STUB'
#!/usr/bin/env bash
echo "pg_dump $*" >> "$STUB_LOG"
echo "DADO-SECRETO-do-titular"
[ -z "${STUB_DUMP_FALHA:-}" ] || { echo "pg_dump: erro" >&2; exit 1; }
STUB
cat > "$RAIZ/container/pg_restore" <<'STUB'
#!/usr/bin/env bash
echo "pg_restore $*" >> "$STUB_LOG"
cat >> "$STUB_BANCO"
[ -z "${STUB_RESTORE_FALHA:-}" ]
STUB
cat > "$RAIZ/container/psql" <<'STUB'
#!/usr/bin/env bash
echo "psql $*" >> "$STUB_LOG"
[ -z "${STUB_PSQL_FALHA:-}" ] || exit 2
echo "${STUB_TABELAS:-0}"
STUB
cat > "$RAIZ/container/pg_isready" <<'STUB'
#!/usr/bin/env bash
exit 0
STUB

# age falso: "cifra" com cabeçalho + rot13 (o marcador em claro deixa de aparecer); decifra só com a chave CHAVE-OK.
cat > "$RAIZ/bin/age" <<'STUB'
#!/usr/bin/env bash
echo "age $*" >> "$STUB_LOG"
dec= chave= saida= entrada=
while [ $# -gt 0 ]; do case "$1" in
  -d|--decrypt) dec=1 ;; -e|--encrypt) ;;
  -r|--recipient) shift ;;
  -i|--identity) chave=$2; shift ;;
  -o|--output) saida=$2; shift ;;
  *) entrada=$1 ;;
esac; shift; done
[ -z "$saida" ] || exec > "$saida"
rot() { tr 'A-Za-z' 'N-ZA-Mn-za-m'; }
if [ -n "$dec" ]; then
  [ "$(cat "$chave")" = CHAVE-OK ] || { echo "age: no identity matched" >&2; exit 1; }
  if [ -n "$entrada" ]; then exec < "$entrada"; fi
  read -r cab; [ "$cab" = AGEFAKE ] || exit 1; rot
else
  [ -z "$entrada" ] || echo "VIOLACAO: age cifrou um arquivo em claro ($entrada)" >> "$STUB_LOG"
  echo AGEFAKE; rot
  [ -z "${STUB_AGE_FALHA:-}" ] || { echo "age: erro" >&2; exit 1; }
fi
STUB

# rclone falso: o destino é o diretório $STUB_REMOTE; `check` compara os bytes de verdade.
cat > "$RAIZ/bin/rclone" <<'STUB'
#!/usr/bin/env bash
echo "rclone $*" >> "$STUB_LOG"
# no momento de cada chamada: nada em claro nos temporários
! grep -rqs DADO-SECRETO "$TMPDIR" || echo "VIOLACAO: dado em claro em disco" >> "$STUB_LOG"
case "$1" in
  copy|copyto)
    [ -z "${STUB_ENVIO_FALHA:-}" ] || { echo "rclone: erro no envio" >&2; exit 1; }
    for f in $(find "$2" -type f); do
      [ "$(stat -c %a "$f")" = 600 ] || echo "VIOLACAO: temporário não é 0600" >> "$STUB_LOG"
      if [ "$1" = copyto ]; then nome=${3##*/}; else nome=${f##*/}; fi
      if [ -n "${STUB_ENVIO_CORROMPE:-}" ]; then head -c 5 "$f" > "$STUB_REMOTE/$nome"; else cp "$f" "$STUB_REMOTE/$nome"; fi
    done ;;
  check)
    [ -z "${STUB_CHECK_FALHA:-}" ] || { echo "rclone: erro no check" >&2; exit 1; }
    n=0
    for f in $(find "$2" -type f); do
      # o nome local pode diferir do remoto (copyto): vale qualquer objeto com o mesmo conteúdo
      achou=; for r in "$STUB_REMOTE"/*; do ! cmp -s "$f" "$r" || achou=1; done
      [ -n "$achou" ] || { echo "rclone: diferença" >&2; exit 1; }; n=$((n + 1))
    done
    [ "$n" -gt 0 ] ;;
  delete) [ -z "${STUB_PODA_FALHA:-}" ] || { echo "rclone: erro na poda" >&2; exit 1; } ;;
  *) echo "rclone falso: subcomando não suportado: $1" >&2; exit 64 ;;
esac
STUB
chmod +x "$RAIZ/bin/"* "$RAIZ/container/"*

PASSOU=0; FALHOU=0
ok()  { PASSOU=$((PASSOU + 1)); echo "  ok   $1"; }
bad() { FALHOU=$((FALHOU + 1)); echo "  FAIL $1"; }
verifica() { local n=$1; if eval "$2"; then ok "$n"; else bad "$n"; fi; }

novo_cenario() {
  C=$(mktemp -d -p "$RAIZ"); mkdir "$C/tmp" "$C/metrics" "$C/remote"
  export STUB_LOG="$C/log" STUB_REMOTE="$C/remote" STUB_BANCO="$C/banco" STUB_EXISTE="$C/container-existe" STUB_CONTAINER="$RAIZ/container"
  : > "$STUB_LOG"
  echo "copia-antiga" > "$C/remote/controle-gastos-20000101T000000Z.dump.age"
  printf '[gdrive]\ntoken = TOKEN-SECRETO\n' > "$C/rclone.conf"
  PROM="$C/metrics/controle_gastos_backup.prom"
  unset STUB_SEM_CONTAINER STUB_DUMP_FALHA STUB_AGE_FALHA STUB_ENVIO_FALHA STUB_ENVIO_CORROMPE STUB_CHECK_FALHA STUB_PODA_FALHA STUB_RESTORE_FALHA STUB_PSQL_FALHA STUB_TABELAS
}
# DOCKER_HOST inválido: se um script escapar do docker falso, não alcança o daemon real.
ambiente() { env PATH="$RAIZ/bin:$PATH" TMPDIR="$C/tmp" DOCKER_HOST=unix:///nonexistent RCLONE_CONFIG="$C/rclone.conf" \
  BACKUP_RECIPIENT=age1teste BACKUP_REMOTE=fake:bkp BACKUP_METRICS_DIR="$C/metrics" POSTGRES_PASSWORD=SENHA-SECRETA "$@"; }
backup() { RC=0; ambiente "$@" "$AQUI/backup.sh" > "$C/out" 2>&1 || RC=$?; }
logou() { grep -q -- "$1" "$STUB_LOG"; }
nlinha() { grep -n -- "$1" "$STUB_LOG" | head -n1 | cut -d: -f1; }
metrica() { awk -v m="controle_gastos_backup_$1" '$1 == m { print $2 }' "$PROM" 2>/dev/null; }
sem_poda() { ! grep -Eq '^rclone (delete|deletefile|purge|cleanup|sync|move|moveto|rmdirs)( |$)' "$STUB_LOG"; }
limpo() { [ -z "$(find "$C/tmp" -mindepth 1)" ]; }
sem_segredo() { ! grep -Eq 'DADO-SECRETO|SENHA-SECRETA|TOKEN-SECRETO' "$C/out" "$STUB_LOG"; }
so_copia_antiga() { [ "$(ls "$C/remote")" = controle-gastos-20000101T000000Z.dump.age ]; }

echo "backup.sh: sucesso"
novo_cenario; ANTES=$(date +%s); backup; DEPOIS=$(date +%s)
NOVO=$(find "$C/remote" -type f ! -name '*20000101*')
verifica "exit 0" 'test "$RC" = 0'
verifica "um arquivo novo no destino, com data/hora UTC no nome" '[[ "${NOVO##*/}" =~ ^controle-gastos-[0-9]{8}T[0-9]{6}Z\.dump\.age$ ]]'
verifica "arquivo no destino é cifrado, sem dado em claro" 'test "$(head -n1 "$NOVO")" = AGEFAKE && ! grep -q DADO-SECRETO "$NOVO"'
verifica "cifra para a chave pública informada" 'logou "^age .*\(-r\|--recipient\) age1teste"'
verifica "dump -Fc com usuário e banco do ambiente do container" 'logou "^pg_dump .*-Fc" && logou "^pg_dump .*usuario_do_container" && logou "^pg_dump .*banco_do_container"'
verifica "ordem: envia, confere, poda" 'test "$(nlinha "^rclone copy")" -lt "$(nlinha "^rclone check")" && test "$(nlinha "^rclone check")" -lt "$(nlinha "^rclone delete")"'
verifica "poda: uma vez, --min-age 492h, sem lixeira, só os backups da raiz" 'test "$(grep -c "^rclone delete fake:bkp" "$STUB_LOG")" = 1 && logou "^rclone delete .*--min-age[ =]492h" && logou "^rclone delete .*--include[ =]controle-gastos-\*\.dump\.age" && logou "^rclone delete .*--max-depth[ =]1\( \|$\)" && logou "^rclone delete .*--drive-use-trash=false"'
verifica "métricas: run_success=1 e último sucesso = agora" 'test "$(metrica last_run_success)" = 1 && test "$(metrica last_success_timestamp_seconds)" -ge "$ANTES" -a "$(metrica last_success_timestamp_seconds)" -le "$DEPOIS"'
verifica "métricas legíveis pelo node-exporter (0644) e sem temporário no diretório" 'test "$(stat -c %a "$PROM")" = 644 && test "$(ls -A "$C/metrics")" = controle_gastos_backup.prom'
verifica "nenhum temporário sobra, nada em claro em disco, temporário 0600" 'limpo && ! logou VIOLACAO'
verifica "nenhum segredo ou dado na saída e nos argumentos" 'sem_segredo'

# falha <nome> <VAR=1 ou VAR vazia>: a mesma bateria para cada ponto de falha, com um sucesso anterior registrado.
falha() {
  local nome=$1; shift
  echo "backup.sh: $nome"
  novo_cenario
  printf 'controle_gastos_backup_last_run_success 1\ncontrole_gastos_backup_last_success_timestamp_seconds 1000000\n' > "$PROM"
  backup "$@"
  verifica "$nome: exit != 0 (e o script existe)" 'test "$RC" != 0 -a "$RC" != 126 -a "$RC" != 127'
  verifica "$nome: run_success=0 e último sucesso inalterado" 'test "$(metrica last_run_success)" = 0 && test "$(metrica last_success_timestamp_seconds)" = 1000000'
  verifica "$nome: cópia anterior preservada" 'test "$(cat "$C/remote/controle-gastos-20000101T000000Z.dump.age")" = copia-antiga'
  verifica "$nome: nada em claro, temporário ou segredo sobra" 'limpo && ! logou VIOLACAO && sem_segredo'
}
falha "sem container do banco" STUB_SEM_CONTAINER=1
verifica "sem container: nada enviado, sem poda" 'so_copia_antiga && sem_poda'
falha "falha no dump" STUB_DUMP_FALHA=1
verifica "dump: nada enviado, sem poda" 'so_copia_antiga && sem_poda'
falha "falha na cifragem" STUB_AGE_FALHA=1
verifica "cifragem: nada enviado, sem poda" 'so_copia_antiga && sem_poda'
falha "falha no envio" STUB_ENVIO_FALHA=1
verifica "envio: sem poda" 'sem_poda'
falha "falha na conferência" STUB_CHECK_FALHA=1
verifica "conferência: sem poda" 'sem_poda'
falha "destino diferente do enviado" STUB_ENVIO_CORROMPE=1
verifica "corrompido: sem poda" 'sem_poda'
falha "falha na poda" STUB_PODA_FALHA=1
falha "sem recipient" BACKUP_RECIPIENT=
verifica "sem recipient: nada enviado, sem poda" 'so_copia_antiga && sem_poda'

echo "backup.sh: primeira execução com falha"
novo_cenario; backup STUB_DUMP_FALHA=1
verifica "sem sucesso anterior: run_success=0 e sem timestamp inventado" 'test "$(metrica last_run_success)" = 0 && test -z "$(metrica last_success_timestamp_seconds)"'

# restore <tabelas-etc...>: prepara um arquivo cifrado pelo age falso e roda restore.sh
restore() {
  echo "DADO-SECRETO-do-titular" | STUB_LOG=/dev/null "$RAIZ/bin/age" -r age1teste > "$C/bkp.dump.age"
  echo "${CHAVE:-CHAVE-OK}" > "$C/chave.txt"
  RC=0; ambiente "$@" "$AQUI/restore.sh" "$C/bkp.dump.age" "$C/chave.txt" ${DESTINO:+"$DESTINO"} > "$C/out" 2>&1 || RC=$?
}
recusou() { [ "$RC" != 0 ] && [ "$RC" != 126 ] && [ "$RC" != 127 ]; }
intacto() { [ ! -s "$STUB_BANCO" ]; }

echo "restore.sh"
novo_cenario; restore
verifica "banco limpo: exit 0 e recebe o dump decifrado" 'test "$RC" = 0 && test "$(cat "$STUB_BANCO")" = DADO-SECRETO-do-titular'
verifica "cria destino descartável postgres:18-alpine sem publicar porta" 'logou "^docker run .*postgres:18-alpine" && ! grep "^docker run" "$STUB_LOG" | grep -Eq -- " (-p|-P|--publish|--publish-all)[ =]"'
verifica "pg_restore com --exit-on-error, após conferir as tabelas" 'logou "^pg_restore .*--exit-on-error" && test "$(nlinha "^psql ")" -lt "$(nlinha "^pg_restore ")"'
verifica "nenhum claro/temporário em disco e nada de dado na saída" 'limpo && ! grep -q DADO-SECRETO "$C/out" && ! grep -rq DADO-SECRETO "$C/tmp"'

novo_cenario; DESTINO=nao-existe restore
verifica "destino informado e inexistente: erro sem criar nem restaurar" 'recusou && intacto && ! logou "^docker \(run\|exec\)"'

novo_cenario; : > "$STUB_EXISTE"; DESTINO=meu-destino restore STUB_TABELAS=7
verifica "destino com tabelas: recusa" 'recusou'
verifica "destino com tabelas: não altera nada (sem pg_restore, sem run/rm/stop)" 'intacto && ! logou "^pg_restore" && ! logou "^docker \(run\|rm\|stop\)" && logou "^docker exec .*meu-destino"'

novo_cenario; : > "$STUB_EXISTE"; restore STUB_PSQL_FALHA=1
verifica "consulta de tabelas falha: recusa sem restaurar" 'recusou && intacto && ! logou "^pg_restore"'
novo_cenario; CHAVE=CHAVE-ERRADA restore
verifica "chave errada: exit != 0, nada restaurado, nada sobra" 'recusou && intacto && limpo'
novo_cenario; restore STUB_RESTORE_FALHA=1
verifica "pg_restore falha: exit != 0, nada sobra, sem dado na saída" 'recusou && limpo && ! grep -q DADO-SECRETO "$C/out"'

echo "agendamento"
TIMER="$AQUI/controle-gastos-backup.timer"
verifica "timer semanal com Persistent=true (executa quando a VPS volta)" 'grep -Eqs "^OnCalendar=(weekly|(Mon|Tue|Wed|Thu|Fri|Sat|Sun) )" "$TIMER" && grep -qs "^Persistent=true" "$TIMER"'

echo; echo "passou: $PASSOU  falhou: $FALHOU"
[ "$FALHOU" = 0 ]
