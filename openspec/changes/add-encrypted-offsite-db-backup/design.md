# Design

## Context

Produção é um Compose em VPS compartilhada; o PostgreSQL 18 vive no volume `postgres-data` (ADR-0012). O deploy é por pull e copia uma lista fixa de arquivos (ADR-0041). O monitoramento (Prometheus, Alertmanager com e-mail, node-exporter) fica no repositório `vps-infra`; o node-exporter já tem o coletor textfile habilitado.

## Goals / Non-Goals

**Goals:** backup semanal cifrado fora da VPS, retenção de 28 dias, alerta de falha/atraso, restauração comprovada.

**Non-Goals:** PITR, backup de arquivos da VPS, imutabilidade, canais de cliente (API, Android, MCP e desktop ficam fora; na web muda só o texto do aviso de privacidade).

## Decisions

1. **Scripts no host com timer systemd** (`OnCalendar` semanal, `Persistent=true`), em `infra/backup/` e instalados à mão como root, como `infra/nginx/install-https.sh`. Alternativas: container de backup no Compose (mais uma imagem e acesso ao destino na stack da app); workflow do GitHub por SSH (o SSH já se mostrou instável e o CI passaria a tocar no banco).
2. **`pg_dump -Fc` dentro do container em execução** (`docker exec`, achado pelos labels do Compose; usuário e banco vêm do ambiente do próprio container). Não lê `runtime.env`, não passa senha por argumento.
3. **Cifrar com `age` para uma chave pública**, em fluxo (`pg_dump | age`), para arquivo temporário 0600 apagado ao sair. `set -o pipefail` garante que falha do dump não vira sucesso. Alternativas: `gpg` (mais configuração), `rclone crypt` (a VPS guardaria a chave que decifra).
4. **Google Drive via `rclone`**, escopo `drive.file` (só enxerga o que o próprio rclone criou), com client ID OAuth próprio e tela de consentimento publicada "Em produção". Em modo "Testing" o refresh token expira em 7 dias, o que quebraria um job semanal. Conta de serviço foi descartada: não tem cota no Drive pessoal. O `rclone.conf` fica em `/etc/controle-gastos-backup/` (root, 0600).
5. **Ordem: dump → cifra → envia → confere (`rclone check`) → poda (`--min-age 492h --drive-use-trash=false --max-depth 1`, só `controle-gastos-*.dump.age`; 492h = 20 dias e 12 h, em horas porque o rclone 1.60 do apt recusa a forma composta) → registra sucesso.** Como a poda é semanal, o corte é 28 dias menos uma semana e folga: nenhuma cópia, nem manual ou fora do horário, passa de 28 dias com o job saudável; em regime semanal ficam 3 cópias. A poda só roda após sucesso: backup quebrado não apaga as cópias que restam (em troca, elas podem passar de 28 dias enquanto o alerta estiver aberto).
6. **Alerta por métrica textfile**: o script grava `controle_gastos_backup_last_success_timestamp_seconds` e `controle_gastos_backup_last_run_success` (escrita atômica; a falha é gravada por `trap`). No `vps-infra`: flag do coletor no node-exporter e regras `BackupFalhou` (`last_run_success == 0`) e `BackupAtrasado` (`time() - timestamp > 8d` ou métrica ausente). Alternativa: serviço externo de heartbeat — mais uma conta e operador.
7. **Restauração na máquina do responsável**: `restore.sh` baixa/recebe o arquivo, decifra com a chave privada e aplica `pg_restore --exit-on-error` num container `postgres:18-alpine` descartável, criado só quando o destino é omitido (destino informado e inexistente é erro). Recusa destino com tabelas.
8. **Testes** em `infra/backup/test.sh`, com `docker` e `rclone` falsos, no padrão de `infra/deploy/test.sh`.

## Risks / Trade-offs

- [Até 7 dias de dados perdidos] → decisão aceita pelo responsável; mudar a frequência é uma linha no timer (e o limite do alerta).
- [VPS comprometida tem o token e pode apagar os backups] → aceito neste corte; escopo `drive.file` limita o dano ao que o rclone criou.
- [Perda da chave privada = backups inúteis] → duas cópias fora da VPS; o teste de restauração prova que a chave funciona.
- [`AUTH_TOTP_ENCRYPTION_KEY` perdida com a VPS: GitHub Secrets não se leem de volta] → guardar cópia da chave no gerenciador de senhas.
- [Restaurar reativa contas excluídas depois do backup] → passo obrigatório no runbook (ADR-0023).
- [Google como operador / transferência internacional] → conteúdo cifrado antes de sair; registrar no inventário; contrato e região seguem pendentes com os demais operadores.
- [Alerta vive na mesma VPS] → cobre falha do job, não queda total da VPS.

## Migration Plan

1. Criar chaves `age`, client OAuth e o remote do rclone.
2. Publicar a mudança no `vps-infra`.
3. Instalar na VPS, rodar o serviço uma vez, forçar uma falha e conferir o e-mail.
4. Restaurar o primeiro backup real e registrar a evidência.

Rollback: desabilitar o timer; nada na aplicação ou no banco muda.

## Open Questions

Nenhuma.
