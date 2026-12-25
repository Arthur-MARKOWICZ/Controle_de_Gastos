## ADDED Requirements

### Requirement: Backup semanal cifrado fora da VPS
O sistema SHALL gerar uma vez por semana um backup completo do banco de produção, cifrá-lo antes de qualquer envio e armazená-lo fora da VPS principal. A VPS MUST NOT guardar a chave capaz de decifrar os backups, e o backup em claro MUST NOT ser gravado em disco.

#### Scenario: Execução semanal bem-sucedida
- **WHEN** chega o horário semanal agendado e o banco está disponível
- **THEN** um arquivo cifrado, identificado por data e hora UTC, passa a existir no destino externo

#### Scenario: VPS desligada no horário
- **WHEN** a VPS estava desligada no horário agendado
- **THEN** o backup é executado quando a VPS volta

#### Scenario: Acesso por terceiro ao destino
- **WHEN** alguém sem a chave privada obtém um arquivo do destino externo
- **THEN** não consegue ler nenhum dado do banco

### Requirement: Falha não gera falso sucesso
Uma execução SHALL ser considerada bem-sucedida somente depois que o dump terminou sem erro e o arquivo no destino foi conferido com o enviado. Saídas e logs MUST NOT conter dados do banco, senhas ou tokens.

#### Scenario: Dump ou envio falha
- **WHEN** o dump, a cifragem ou o envio falha
- **THEN** a execução termina com erro, o registro de último sucesso não muda e nenhuma cópia anterior é apagada

### Requirement: Retenção de 28 dias
Após cada backup bem-sucedido, o sistema SHALL apagar definitivamente os backups que passariam de 28 dias antes da próxima execução semanal (os com mais de 20 dias e 12 horas), de modo que, com o job semanal saudável, nenhuma cópia passe de 28 dias. Enquanto o job falhar, as cópias restantes MUST NOT ser apagadas. A exclusão de conta SHALL ser considerada propagada aos backups quando essas cópias expiram.

#### Scenario: Expiração após sucesso
- **WHEN** um backup é concluído e há arquivo com mais de 20 dias e 12 horas
- **THEN** o arquivo antigo é removido do destino sem ficar na lixeira

#### Scenario: Restauração anterior a uma exclusão de conta
- **WHEN** um backup é restaurado em produção e contém conta excluída depois dele
- **THEN** o procedimento exige reaplicar a exclusão antes de reabrir o acesso, ou registrar que a lista de exclusões se perdeu

### Requirement: Alerta de falha ou atraso
O sistema SHALL avisar o responsável por e-mail quando uma execução falhar e quando o último sucesso tiver mais de 8 dias, inclusive se o agendamento não tiver rodado.

#### Scenario: Execução com falha
- **WHEN** uma execução termina com erro
- **THEN** o responsável recebe um alerta

#### Scenario: Job parado
- **WHEN** passam mais de 8 dias sem backup bem-sucedido
- **THEN** o responsável recebe um alerta

### Requirement: Restauração comprovada
O projeto SHALL manter um procedimento que restaura um backup em um banco limpo e isolado da produção, e SHALL registrar ao menos um teste real com data, arquivo usado, versão do schema e resultado, sem dados pessoais.

#### Scenario: Teste de restauração
- **WHEN** o responsável restaura um backup real com a chave privada
- **THEN** o banco limpo recebe o schema e os dados sem erro e o resultado é registrado em `docs/deploy/`

#### Scenario: Banco de destino não vazio
- **WHEN** a restauração aponta para um banco que já tem tabelas
- **THEN** o procedimento recusa e não altera nada
