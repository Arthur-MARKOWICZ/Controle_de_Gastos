# Tasks

## 1. Backup (TDD)

- [x] 1.1 Escrever `infra/backup/test.sh` com `docker`, `age` e `rclone` falsos: sucesso; falha no dump, na cifragem, no envio e na conferência (sem poda, sem atualizar último sucesso); poda só após sucesso; nenhum arquivo em claro ou temporário sobra; testes falhando
- [x] 1.2 Implementar `infra/backup/backup.sh` (dump, cifra, envio, conferência, poda, métricas) até os testes passarem
- [x] 1.3 Ligar `infra/backup/test.sh` ao alvo `deploy-check` do `Makefile` e conferir se o CI roda esse alvo (se não, adicionar o passo)

## 2. Instalação e restauração

- [x] 2.1 Criar as unidades systemd (semanal, `Persistent=true`) e `infra/backup/install.sh`
- [x] 2.2 TDD de `infra/backup/restore.sh`: decifra, restaura em container descartável, recusa destino com tabelas

## 3. Alerta (repositório `vps-infra`)

- [x] 3.1 Habilitar o coletor textfile no node-exporter, montando o diretório das métricas
- [x] 3.2 Adicionar as regras `BackupFalhou` e `BackupAtrasado` e validar com `promtool check rules`

## 4. Documentação

- [x] 4.1 Criar `docs/decisions/0055-backup-cifrado-semanal.md` (registrar o desvio do "diário" da #180)
- [x] 4.2 Criar `docs/deploy/backup-e-restauracao.md`: chaves, OAuth "Em produção", instalação, retenção de 28 dias, restauração, reaplicação de exclusões e cópia da chave TOTP
- [x] 4.3 Atualizar `docs/privacy/` (inventário, borda HTTPS, operação de renda), `docs/deploy/https-producao.md` e `docs/product/production-readiness.md`

## 5. Ativação em produção (exige o responsável)

- [ ] 5.1 Gerar o par `age` (privada fora da VPS, duas cópias) e configurar o remote do Google Drive
- [ ] 5.2 Instalar na VPS, executar um backup real e conferir o arquivo no Drive
- [ ] 5.3 Forçar uma falha e confirmar o e-mail de alerta
- [ ] 5.4 Restaurar o backup real em banco limpo e registrar a evidência em `docs/deploy/`
