#!/usr/bin/env bash
# Backup cifrado do PostgreSQL para fora da VPS (ADR-0055). Variáveis: BACKUP_RECIPIENT, BACKUP_REMOTE,
# BACKUP_METRICS_DIR e RCLONE_CONFIG (nativa do rclone). Ver docs/deploy/backup-e-restauracao.md.
set -Eeuo pipefail
umask 077

: "${BACKUP_METRICS_DIR:?BACKUP_METRICS_DIR é obrigatória}"
readonly PROM="$BACKUP_METRICS_DIR/controle_gastos_backup.prom"
tmp=
prom_tmp=

# Único ponto que grava as métricas, em sucesso ou falha.
encerra() {
  local status=$? ok=0 sucesso=
  if [ "$status" -eq 0 ]; then
    ok=1
    sucesso=$(date +%s)
  elif [ -f "$PROM" ]; then
    sucesso=$(awk '$1 == "controle_gastos_backup_last_success_timestamp_seconds" && $2 ~ /^[0-9]+$/ { print $2 }' "$PROM")
  fi
  [ -z "$tmp" ] || rm -rf "$tmp"
  prom_tmp=$(mktemp "$BACKUP_METRICS_DIR/.backup.XXXXXX")
  {
    echo "controle_gastos_backup_last_run_success $ok"
    [ -z "$sucesso" ] || echo "controle_gastos_backup_last_success_timestamp_seconds $sucesso"
  } >"$prom_tmp"
  chmod 0644 "$prom_tmp"
  mv -fT "$prom_tmp" "$PROM"
}
trap encerra EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

: "${BACKUP_RECIPIENT:?BACKUP_RECIPIENT é obrigatória}"
: "${BACKUP_REMOTE:?BACKUP_REMOTE é obrigatória}"

cid=$(docker ps -q \
  --filter label=com.docker.compose.project=controle-gastos \
  --filter label=com.docker.compose.service=postgres)
if [ -z "$cid" ] || [[ $cid == *$'\n'* ]]; then
  echo "ERRO: esperado exatamente um container postgres do projeto controle-gastos em execução" >&2
  exit 1
fi

# Na recuperação de um horário perdido (boot), o banco pode ainda estar subindo.
for _ in $(seq 60); do
  docker exec "$cid" pg_isready -q -h 127.0.0.1 && break
  sleep 2
done

tmp=$(mktemp -d)
readonly nome="controle-gastos-$(date -u +%Y%m%dT%H%M%SZ).dump.age"

# O dump em claro só existe no pipe; pipefail impede que falha do pg_dump vire sucesso.
docker exec "$cid" sh -c 'exec pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
  | age -r "$BACKUP_RECIPIENT" >"$tmp/$nome"

rclone copyto "$tmp/$nome" "$BACKUP_REMOTE/$nome"
rclone check "$tmp" "$BACKUP_REMOTE" --one-way

# Só chega aqui com a cópia nova conferida. A poda é semanal: 492h (20d12h) apaga o que passaria de 28 dias
# antes da próxima, inclusive cópias fora do horário. Em horas porque o rclone 1.60 do apt não entende "20d12h".
rclone delete "$BACKUP_REMOTE" --min-age 492h --drive-use-trash=false \
  --max-depth 1 --include 'controle-gastos-*.dump.age'

echo "backup concluído: $nome"
