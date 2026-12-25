# Backup e restauração do PostgreSQL

Decisão: [ADR-0055](../decisions/0055-backup-cifrado-semanal.md). Backup
semanal (domingo, 03:00 de Brasília), cifrado na VPS com `age`, enviado ao
Google Drive. Nenhuma cópia passa de **28 dias** com o job saudável (ver
[Retenção](#retenção)).

**Estado:** ainda não há evidência de execução em produção; ver
[Evidências](#evidências-de-restauração).

## 1. Chaves (na máquina do responsável, nunca na VPS)

```bash
(umask 077; age-keygen -o controle-gastos-backup.key)   # imprime a chave pública (age1...)
```

- Guarde **duas cópias** da chave privada fora da VPS (ex.: gerenciador de
  senhas e mídia offline). Sem ela os backups são irrecuperáveis.
- Guarde também no gerenciador de senhas `AUTH_TOTP_ENCRYPTION_KEY` e as chaves
  VAPID do `runtime.env`: o dump não as contém, os GitHub Secrets não podem ser
  lidos de volta e sem a chave TOTP o MFA restaurado não funciona.

## 2. Destino no Google Drive

1. No Google Cloud, crie um projeto, habilite a Drive API e crie um client OAuth
   do tipo "App para computador".
2. Publique a tela de consentimento **"Em produção"**. Em "Testing" o refresh
   token expira em 7 dias e o backup semanal quebra.
3. Na VPS, como root, crie o remote `gdrive` com o seu client ID e escopo
   `drive.file` (o rclone só enxerga o que ele mesmo criou). Sem navegador na
   VPS, responda "não" à autoconfiguração e siga o `rclone authorize` indicado.

```bash
sudo apt-get install -y age rclone
sudo install -d -m 700 /etc/controle-gastos-backup
sudo RCLONE_CONFIG=/etc/controle-gastos-backup/rclone.conf rclone config
```

## 3. Instalação na VPS

Requer a observabilidade do `vps-infra` no ar (diretório
`/var/lib/node-exporter-textfile` e regras `BackupFalhou`/`BackupAtrasado`).
A partir de um clone deste repositório:

```bash
sudo infra/backup/install.sh age1SUA_CHAVE_PUBLICA     # destino padrão: gdrive:controle-gastos-backup
sudo systemctl start controle-gastos-backup.service    # primeiro backup
sudo journalctl -u controle-gastos-backup.service -n 30
cat /var/lib/node-exporter-textfile/controle_gastos_backup.prom
sudo systemctl list-timers controle-gastos-backup.timer
```

O deploy por pull não atualiza esses arquivos: repita o `install.sh` quando
`infra/backup/` mudar.

### Teste do alerta

```bash
sudo mv /etc/controle-gastos-backup/rclone.conf{,.off}
sudo systemctl start controle-gastos-backup.service    # deve falhar
# confirme o e-mail BackupFalhou e restaure:
sudo mv /etc/controle-gastos-backup/rclone.conf{.off,}
sudo systemctl start controle-gastos-backup.service
```

## 4. Restauração (teste ou desastre)

Na máquina do responsável, com Docker, `age` e um clone deste repositório.
Baixe o arquivo `controle-gastos-AAAAMMDDTHHMMSSZ.dump.age` pelo Drive e rode:

```bash
infra/backup/restore.sh controle-gastos-....dump.age controle-gastos-backup.key
docker exec controle-gastos-restore psql -U controle_gastos -d controle_gastos -tAc \
  "select version from flyway_schema_history where success order by installed_rank desc limit 1"
docker rm -fv controle-gastos-restore     # apaga os dados restaurados (obrigatório após o teste)
```

Sem o terceiro argumento, o container de destino é criado sem rede. Um destino
informado precisa existir. O script recusa destino com tabelas.

### Restaurar em produção

1. Mantenha o acesso fechado: backend, web e Nginx parados. Se o banco antigo
   ainda abrir, **antes de descartá-lo** anote as contas excluídas:
   `select id from user_account where status = 'DELETED';`
2. Suba só o `postgres` com volume novo e a mesma versão da aplicação.
3. Restaure direto da sua máquina, sem levar a chave à VPS:

```bash
DOCKER_HOST=ssh://USUARIO@VPS infra/backup/restore.sh ARQUIVO.dump.age CHAVE controle-gastos-postgres-1
```

4. **Reaplique as exclusões de conta** ([ADR-0023](../decisions/0023-exclusao-do-titular-e-fks-de-autoria.md))
   antes de reabrir o acesso. Se o banco antigo se perdeu, a lista se perdeu:
   registre isso em Evidências, com data, e avalie comunicar os titulares.
5. Só então suba o restante e reabra o Nginx.

#### Reaplicar uma exclusão

Não há comando de operador na aplicação. O SQL abaixo repete
`TitularRightsService.eraseFinancialData` (gerado do próprio código, na versão
implantada) e `AccountClosureService.closeVerifiedAccount` (copiado à mão:
confira se o método mudou).

```bash
grep -o 'DELETE FROM [a-z_]* WHERE [a-z_]* = ?' \
  backend/src/main/java/br/com/controlegastos/privacy/application/TitularRightsService.java \
  | sed "s/?\$/:'id';/" > reaplicar.sql
cat >> reaplicar.sql <<'SQL'
DELETE FROM auth_session WHERE user_id = :'id';
DELETE FROM password_reset_token WHERE user_id = :'id';
DELETE FROM recovery_code WHERE user_id = :'id';
DELETE FROM totp_credential WHERE user_id = :'id';
DELETE FROM mfa_login_challenge WHERE user_id = :'id';
DELETE FROM identity_provider_link WHERE user_id = :'id';
DELETE FROM oauth_authorization_state WHERE linking_user_id = :'id';
DELETE FROM oauth_mobile_handoff WHERE user_id = :'id';
DELETE FROM oauth_reauth_proof WHERE user_id = :'id';
UPDATE user_account SET email_normalized = 'deleted-' || id || '@invalid.local', email_verified_at = NULL,
  password_hash = NULL, password_changed_at = NULL, status = 'DELETED', updated_at = now() WHERE id = :'id';
SQL
# uma vez por conta, na VPS ou com DOCKER_HOST=ssh://...
docker exec -i controle-gastos-postgres-1 sh -c \
  'psql -v ON_ERROR_STOP=1 --single-transaction -v id="$1" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' sh UUID < reaplicar.sql
```

## Retenção

Cada backup bem-sucedido apaga definitivamente as cópias com mais de 20 dias e
12 h, isto é, as que passariam de 28 dias antes da próxima execução. Com o job
semanal saudável, nenhuma cópia passa de 28 dias e ficam **3** cópias (0, 7 e 14
dias logo após o job): há como voltar de 2 a 3 semanas. A exclusão de conta está
propagada aos backups quando elas expiram. Com o job falhando ou uma semana
pulada, cópias podem passar de 28 dias: resolva o alerta ou apague à mão.

## Evidências de restauração

Registrar data, arquivo usado, versão do schema e resultado, sem dados pessoais.

| Data | Arquivo | Versão do schema | Resultado |
|---|---|---|---|
| _pendente (backup real de produção)_ | | | |
