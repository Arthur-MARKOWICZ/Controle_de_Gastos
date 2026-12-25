# Proposal

## Why

Não há nenhuma rotina de backup do PostgreSQL: uma falha de disco, erro de migração ou incidente na VPS apaga de vez o histórico financeiro dos usuários. A issue #180 marca isso como P0, bloqueador de produção (é a pendência DB-004).

## What Changes

- Backup **semanal** automático do PostgreSQL de produção, cifrado na própria VPS (chave pública; a privada fica fora da VPS) antes de sair dela.
- Cópia enviada ao Google Drive do controlador; nenhuma cópia passa de 28 dias com o job semanal saudável (a poda semanal apaga as com mais de 20 dias e 12 h).
- Alerta por e-mail quando o backup falha ou quando não há backup bem-sucedido há mais de 8 dias.
- Procedimento de restauração em banco limpo, com um teste real executado e a evidência registrada.
- Runbook e política de retenção em `docs/deploy/`; atualização dos documentos de privacidade.

**Desvio do critério da issue:** a #180 pede backup **diário**. O responsável pelo projeto decidiu por semanal e aceitou que uma perda da VPS pode apagar até 7 dias de dados.

### Fora do escopo

- Arquivamento de WAL / recuperação em ponto no tempo.
- Backup de `runtime.env`, certificados, imagens ou de outros projetos da VPS. As chaves do `runtime.env` necessárias para ler o banco restaurado são guardadas à mão pelo responsável (ver runbook).
- Restauração automática ou agendada; o teste é manual.
- Imutabilidade do destino (object lock) e segundo destino.
- Mudanças em API, Android, MCP e desktop; na web, só o texto do aviso de privacidade (Google Drive como operador e retenção).

## Capabilities

### New Capabilities
- `privacy/database-backup`: backup cifrado fora da VPS, retenção, alerta de falha e restauração.

### Modified Capabilities

Nenhuma.

## Impact

- Novo diretório `infra/backup/` (scripts, unidades systemd, testes), instalado à mão na VPS; o deploy por pull não muda.
- Dependências na VPS: `age` e `rclone`.
- **Outro repositório (`vps-infra`)**: coletor textfile no node-exporter e duas regras de alerta.
- Novo operador de dados: Google (Drive), recebendo só conteúdo cifrado.
- ADRs: novo ADR-0055 (backup). Restringem: ADR-0003 (privacidade), ADR-0012 (VPS), ADR-0023 (exclusão do titular e propagação a backups), ADR-0041 (`runtime.env` e deploy por pull).
