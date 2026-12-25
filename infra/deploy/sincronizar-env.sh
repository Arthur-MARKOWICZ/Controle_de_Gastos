#!/usr/bin/env bash
# Valida os segredos de produção (vindos do ambiente) e grava o runtime.env na VPS por SSH.
# Escrita remota atômica e 0600, só se o stream chegou inteiro (última linha "# fim"); a conexão é repetida só no exit 255
# do ssh (a perda é no caminho runner -> VPS). As constantes de produção vêm de constantes-producao.env (fonte única com o deploy.yml).
# Ambiente: DEPLOY_HOST/PORT/USER, PUBLIC_APP_URL e os segredos do deploy; SSH_BIN, SSH_TENTATIVAS e SSH_PAUSA (testes).
set -Eeuo pipefail
set +x # nunca ecoar valores

SSH_BIN=${SSH_BIN:-ssh}
SSH_TENTATIVAS=${SSH_TENTATIVAS:-4}
SSH_PAUSA=${SSH_PAUSA:-10}
BASE_DIR=${BASE_DIR:-/srv/controle-gastos}
AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
erro() { echo "ERRO: $*" >&2; exit 1; }

obrigatorias=(PUBLIC_APP_URL POSTGRES_DB POSTGRES_USER POSTGRES_PASSWORD AUTH_JWT_SECRET AUTH_ATTEMPT_HMAC_SECRET \
  AUTH_TOTP_ENCRYPTION_KEY GMAIL_SMTP_USERNAME GMAIL_SMTP_APP_PASSWORD)
# Login social, Web Push (ADR-0033) e cotação (ADR-0035) são opcionais: vazios desligam o recurso.
opcionais=(GOOGLE_OAUTH_CLIENT_ID GOOGLE_OAUTH_CLIENT_SECRET GITHUB_OAUTH_CLIENT_ID GITHUB_OAUTH_CLIENT_SECRET \
  NOTIFICATIONS_VAPID_PUBLIC_KEY NOTIFICATIONS_VAPID_PRIVATE_KEY NOTIFICATIONS_VAPID_SUBJECT INVESTMENTS_QUOTES_BRAPI_TOKEN INVESTMENTS_QUOTES_BOLSAI_KEY)

for v in DEPLOY_HOST DEPLOY_PORT DEPLOY_USER "${obrigatorias[@]}"; do
  [ -n "${!v:-}" ] || erro "$v ausente ou vazio"
done
[ "$DEPLOY_USER" = deploy ] || erro "DEPLOY_USER deve ser deploy"
[ "${#AUTH_JWT_SECRET}" -ge 32 ] || erro "AUTH_JWT_SECRET deve ter ao menos 32 caracteres"
[ "${#AUTH_ATTEMPT_HMAC_SECRET}" -ge 32 ] || erro "AUTH_ATTEMPT_HMAC_SECRET deve ter ao menos 32 caracteres"
[[ $PUBLIC_APP_URL == https://* ]] || erro "PUBLIC_APP_URL deve iniciar com https://"
dominio=${PUBLIC_APP_URL#https://}
printf '%s' "$dominio" | grep -Eq '^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$' \
  || erro "PUBLIC_APP_URL deve conter somente https:// e um domínio completo válido, sem porta, caminho, query ou fragmento"
[[ $POSTGRES_DB =~ ^[A-Za-z0-9_]+$ ]] || erro "POSTGRES_DB aceita apenas letras, números e underscore"
[[ $POSTGRES_USER =~ ^[A-Za-z0-9_]+$ ]] || erro "POSTGRES_USER aceita apenas letras, números e underscore"
for v in "${obrigatorias[@]}" "${opcionais[@]}"; do
  case "${!v:-}" in *$'\n'*) erro "variáveis de produção não podem conter quebra de linha ($v)" ;; esac
done

conteudo() {
  # Quem carrega o arquivo (puxador, rollback, hook) não repete as constantes de produção.
  grep -Ev '^(#|$)' "$AQUI/constantes-producao.env" | sed 's/^/export /'
  printf 'export AUTH_ALLOWED_ORIGINS=%q\nexport NEXT_PUBLIC_API_URL=%q\n' "$PUBLIC_APP_URL" "$PUBLIC_APP_URL"
  for v in "${obrigatorias[@]}" "${opcionais[@]}"; do printf 'export %s=%q\n' "$v" "${!v:-}"; done
  echo "# fim" # sentinela: quem lê o arquivo recusa um stream truncado
}

ssh_args=(-o BatchMode=yes -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes -o ConnectTimeout=15 -o ConnectionAttempts=3 \
  -o ServerAliveInterval=15 -o ServerAliveCountMax=3 -p "$DEPLOY_PORT" "$DEPLOY_USER@$DEPLOY_HOST")
# umask 077 + .new + conferência da sentinela + mv: o runtime.env nunca fica pela metade nem legível por outros.
remoto="set -eu; umask 077; cd $BASE_DIR; trap 'rm -f runtime.env.new' EXIT; rm -f runtime.env.new; cat > runtime.env.new; \
[ \"\$(tail -n1 runtime.env.new)\" = '# fim' ] || { echo 'ERRO: runtime.env.new truncado (sem a sentinela); runtime.env mantido' >&2; exit 1; }; \
chmod 0600 runtime.env.new; mv -f runtime.env.new runtime.env"

for ((i = 1; i <= SSH_TENTATIVAS; i++)); do
  rc=0
  if ! conteudo | "$SSH_BIN" "${ssh_args[@]}" "$remoto"; then
    st=("${PIPESTATUS[@]}"); rc=${st[1]}; [ "$rc" -ne 0 ] || rc=${st[0]}
  fi
  if [ "$rc" -eq 0 ]; then
    echo ">>> runtime.env gravado em $BASE_DIR (tentativa $i)."
    exit 0
  fi
  # Só 255 (falha de conexão do ssh) é transitório; qualquer outro código é erro do comando remoto e não adianta repetir.
  [ "$rc" -eq 255 ] || erro "gravação remota falhou (exit $rc); o runtime.env da VPS não foi alterado"
  echo "AVISO: tentativa $i/$SSH_TENTATIVAS falhou (ssh exit 255; causa acima)" >&2
  [ "$i" -ge "$SSH_TENTATIVAS" ] || sleep "$SSH_PAUSA"
done
erro "SSH falhou após $SSH_TENTATIVAS tentativas; o runtime.env da VPS não foi alterado. Confira se o sshd escuta na porta de DEPLOY_PORT, se DEPLOY_HOST está certo e se o firewall libera essa porta"
