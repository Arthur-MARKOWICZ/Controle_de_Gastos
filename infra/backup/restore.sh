#!/usr/bin/env bash
# Restaura um backup cifrado em um banco vazio. A chave privada nunca vai para a VPS:
# rode na máquina do responsável (ADR-0055, docs/deploy/backup-e-restauracao.md).
set -Eeuo pipefail

if [ $# -lt 2 ] || [ $# -gt 3 ]; then
  echo "uso: $0 <arquivo.dump.age> <arquivo-da-chave-privada> [container-destino]" >&2
  exit 64
fi
readonly arquivo=$1 chave=$2 destino=${3:-controle-gastos-restore}
[ -r "$arquivo" ] || { echo "ERRO: arquivo de backup ilegível: $arquivo" >&2; exit 1; }
[ -r "$chave" ] || { echo "ERRO: chave ilegível: $chave" >&2; exit 1; }

# Só cria quando o destino é omitido: um nome digitado errado (ex.: o de produção) não vira um banco novo.
if ! docker container inspect "$destino" >/dev/null 2>&1; then
  [ $# -eq 2 ] || { echo "ERRO: container de destino não existe: $destino" >&2; exit 1; }
  # Sem rede: só alcançável por `docker exec`, por isso a autenticação `trust` basta.
  docker run -d --name "$destino" --network none \
    -e POSTGRES_HOST_AUTH_METHOD=trust \
    -e POSTGRES_USER=controle_gastos -e POSTGRES_DB=controle_gastos \
    postgres:18-alpine >/dev/null
fi

# -h 127.0.0.1: o servidor temporário da inicialização só escuta no socket.
for _ in $(seq 60); do
  docker exec "$destino" pg_isready -q -h 127.0.0.1 && break
  sleep 1
done

readonly consulta="select count(*) from pg_catalog.pg_tables where schemaname not in ('pg_catalog', 'information_schema')"
tabelas=$(docker exec "$destino" sh -c \
  'exec psql -U "${POSTGRES_USER:-postgres}" -d "${POSTGRES_DB:-${POSTGRES_USER:-postgres}}" -tAc "$1"' sh "$consulta")
if [ "$tabelas" != 0 ]; then
  echo "ERRO: o banco de destino ($destino) não está vazio; nada foi alterado" >&2
  exit 1
fi

# --single-transaction: restauração que falha não deixa o destino pela metade.
age -d -i "$chave" "$arquivo" | docker exec -i "$destino" sh -c \
  'exec pg_restore --exit-on-error --single-transaction --no-owner --no-privileges -U "${POSTGRES_USER:-postgres}" -d "${POSTGRES_DB:-${POSTGRES_USER:-postgres}}"'

echo "restauração concluída no container $destino"
