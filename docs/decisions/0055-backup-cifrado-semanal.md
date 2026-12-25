# ADR-0055: Backup semanal cifrado do PostgreSQL fora da VPS

## Status

Aceito. A frequência semanal é decisão explícita do responsável pelo projeto.
A ativação em produção depende das etapas do
[runbook](../deploy/backup-e-restauracao.md).

## Data

2026-12-25

## Contexto

Não havia rotina de backup do PostgreSQL (pendência DB-004, issue #180): perder
o disco da VPS apagaria o histórico financeiro. O dado é pessoal e financeiro
([ADR-0003](0003-privacidade-desde-a-concepcao.md)), o banco roda no Compose em
VPS compartilhada ([ADR-0012](0012-nginx-central-e-https-por-subdominio.md)) e o
deploy por pull não toca em scripts do host
([ADR-0041](0041-deploy-por-pull-do-ghcr.md)).

## Decisão

- Scripts em `infra/backup/`, instalados à mão como root, com timer systemd
  semanal e `Persistent=true`.
- `pg_dump -Fc` dentro do container, cifrado em fluxo com `age` para uma chave
  pública; a chave privada nunca fica na VPS.
- Google Drive via `rclone`, escopo `drive.file` e client OAuth próprio
  publicado "Em produção".
- Envia, confere (`rclone check`) e só então apaga, sem passar pela lixeira, as
  cópias com mais de 20 dias e 12 h: como a poda é semanal, é isso que impede
  qualquer cópia (inclusive manual ou fora do horário) de passar de 28 dias com o
  job saudável. Em regime semanal ficam **3** cópias (0, 7 e 14 dias), não 4.
- Sucesso e falha em métricas textfile; alertas `BackupFalhou` e
  `BackupAtrasado` (mais de 8 dias) no repositório `vps-infra`.
- Restauração manual, na máquina do responsável, em banco vazio.

## Desvio do critério da issue #180

A issue pede backup **diário**. Foi escolhido **semanal**: perder a VPS pode
apagar até 7 dias de dados. Voltar ao diário é mudar o `OnCalendar` do timer, o
`--min-age` (28 dias menos o intervalo entre execuções, com folga) e o limite de `BackupAtrasado`.

## Alternativas consideradas

- Container de backup no Compose: mais uma imagem e acesso ao destino dentro da
  stack da aplicação.
- Workflow do GitHub por SSH: SSH instável e o CI passaria a tocar no banco.
- `gpg` (mais configuração) ou `rclone crypt` (a VPS guardaria a chave que
  decifra).
- Conta de serviço do Google: não tem cota no Drive pessoal.
- Heartbeat externo: mais uma conta e mais um operador.

## Consequências

- Google passa a ser operador, recebendo somente conteúdo cifrado.
- A VPS tem o token do Drive: se comprometida, os backups podem ser apagados.
- Perder a chave privada inutiliza os backups; `AUTH_TOTP_ENCRYPTION_KEY` e as
  chaves VAPID precisam de cópia própria.
- Se o backup quebrar (a poda para) ou uma semana for pulada, cópias podem passar de 28 dias enquanto o
  alerta estiver aberto.
- O alerta vive na mesma VPS: cobre falha do job, não a queda da máquina.
- Sem PITR, imutabilidade ou segundo destino neste corte.
