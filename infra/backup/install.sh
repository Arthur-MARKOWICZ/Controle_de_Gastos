#!/usr/bin/env bash
# Instala o backup semanal na VPS. Rodar como root:
#   infra/backup/install.sh <chave-publica-age> [destino-rclone]
set -Eeuo pipefail

fail() { printf 'ERRO: %s\n' "$1" >&2; exit 1; }

[ "$EUID" -eq 0 ] || fail 'execute como root'
[ $# -ge 1 ] && [ $# -le 2 ] || fail "uso: $0 <chave-publica-age> [destino-rclone]"
readonly recipient=$1 remote=${2:-gdrive:controle-gastos-backup}
[[ $recipient =~ ^age1[0-9a-z]{58}$ ]] || fail 'chave pública age inválida (nunca informe a privada)'
[[ $remote =~ ^[A-Za-z0-9_-]+:[A-Za-z0-9_./-]+$ ]] || fail 'destino rclone inválido (esperado remote:pasta)'

readonly origem=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
readonly lib=/usr/local/lib/controle-gastos-backup
readonly conf=/etc/controle-gastos-backup
# Criado pela observabilidade (vps-infra), com o dono que o puxador de deploy precisa.
readonly metricas=/var/lib/node-exporter-textfile

command -v docker >/dev/null || fail 'docker não encontrado'
if ! command -v age >/dev/null || ! command -v rclone >/dev/null; then
  apt-get update
  DEBIAN_FRONTEND=noninteractive apt-get install -y age rclone
fi
[ -d "$metricas" ] || fail "diretório $metricas ausente; suba antes a observabilidade do vps-infra (ver o README dele)"
install -d -m 0700 "$conf"
[ -s "$conf/rclone.conf" ] \
  || fail "configure antes o remote: RCLONE_CONFIG=$conf/rclone.conf rclone config (ver docs/deploy/backup-e-restauracao.md)"
chmod 0600 "$conf/rclone.conf"

(
  umask 077
  printf '%s\n' \
    "BACKUP_RECIPIENT=$recipient" \
    "BACKUP_REMOTE=$remote" \
    "BACKUP_METRICS_DIR=$metricas" \
    "RCLONE_CONFIG=$conf/rclone.conf" >"$conf/backup.env"
)

install -d -m 0755 "$lib"
install -m 0755 "$origem/backup.sh" "$lib/backup.sh"
install -m 0644 "$origem/controle-gastos-backup.service" "$origem/controle-gastos-backup.timer" /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now controle-gastos-backup.timer

echo 'instalado. Rode o primeiro backup: systemctl start controle-gastos-backup.service'
