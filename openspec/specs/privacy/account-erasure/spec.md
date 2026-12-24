# privacy/account-erasure Specification

## Purpose
Garante que a exclusão da conta apague os dados financeiros e pessoais do titular sem destruir o histórico de verbas de terceiros.

## Requirements

### Requirement: Exclusão apaga os dados próprios restantes
A exclusão da conta SHALL apagar também as rendas extras (inclusive já removidas), os fechamentos de mês vistos e os alertas do titular, na mesma transação dos demais dados.

#### Scenario: Proprietário exclui a conta
- **GIVEN** o titular tem renda extra de "250.00", um fechamento visto e um alerta
- **WHEN** ele exclui a conta com a senha correta
- **THEN** nenhum desses registros permanece

#### Scenario: Terceiro não é afetado
- **GIVEN** outra pessoa tem renda extra e alertas
- **WHEN** o titular exclui a própria conta
- **THEN** os registros dela permanecem

#### Scenario: Participante em verba alheia
- **GIVEN** o titular registrou um acerto numa verba de outra pessoa
- **WHEN** ele exclui a conta
- **THEN** o acerto permanece no histórico da verba, ligado só ao identificador da conta anonimizada

#### Scenario: Senha incorreta
- **WHEN** a exclusão é pedida com senha incorreta
- **THEN** nada é apagado
