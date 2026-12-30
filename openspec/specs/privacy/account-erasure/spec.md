# privacy/account-erasure Specification

## Purpose
Garante que a exclusão da conta apague os dados financeiros e pessoais do titular sem destruir o histórico de verbas de terceiros, com reautenticação por senha ou por login social.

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

### Requirement: Reautenticação por senha ou prova OAuth
A exclusão SHALL exigir sessão autenticada e exatamente uma prova: `password` quando `hasPassword` é verdadeiro, ou `reauthToken` quando a conta não tem senha. A prova OAuth MUST ser de uso único, expirar em 5 minutos e estar vinculada ao `userId` e à sessão atual. TOTP/MFA MUST NOT ser exigido nesta operação.

#### Scenario: Conta com senha e senha correta
- **GIVEN** o titular tem senha
- **WHEN** ele exclui a conta com a senha correta
- **THEN** a API responde `204` e a conta fica `DELETED`

#### Scenario: Conta só social com reauthToken válido
- **GIVEN** o titular não tem senha e concluiu a reautenticação OAuth na sessão atual
- **WHEN** ele exclui a conta com o `reauthToken` emitido
- **THEN** a API responde `204`

#### Scenario: reauthToken inválido, expirado ou reutilizado
- **WHEN** a exclusão usa token desconhecido, expirado ou já consumido
- **THEN** a API responde `401` e nada é apagado

#### Scenario: reauthToken de outro usuário ou de outra sessão
- **WHEN** o token pertence a outro titular ou a outra sessão
- **THEN** a API responde `401` e nada é apagado

#### Scenario: Sem sessão
- **WHEN** a exclusão é pedida sem autenticação
- **THEN** a API responde `401`

### Requirement: Finalidade OAuth REAUTH
O fluxo OAuth de Google e GitHub SHALL aceitar a finalidade `REAUTH` na Web e no cliente mobile, com `state` anti-CSRF, uso único, expiração curta, vínculo ao titular e à sessão, e rate limit. O callback MUST NOT criar conta, iniciar sessão nova nem vincular provedor.

#### Scenario: Reauth Web Google
- **GIVEN** o titular autenticado sem senha e com Google vinculado
- **WHEN** ele inicia `REAUTH` e o callback devolve a identidade Google já vinculada à mesma conta
- **THEN** a API emite um `reauthToken` e redireciona para `/configuracoes`

#### Scenario: State CSRF inválido
- **WHEN** o callback chega com `state` ausente, expirado, de outro provider ou já consumido
- **THEN** a reautenticação falha e nenhum `reauthToken` é emitido

#### Scenario: Identidade de outro titular
- **WHEN** o provider devolve uma identidade vinculada a outra conta
- **THEN** a reautenticação falha e nenhum `reauthToken` é emitido
- **AND** a Web volta para `/configuracoes?reauthError=oauth_failed`
- **AND** o cliente mobile volta pelo App Link com `error=oauth_failed`

### Requirement: Exclusão da conta apaga a divisão de renda salva
A exclusão da conta SHALL apagar a divisão salva e suas partes, sem afetar as de outras pessoas.

#### Scenario: Conta excluída
- **GIVEN** duas pessoas com divisão salva
- **WHEN** uma exclui a conta
- **THEN** a divisão dela deixa de existir e a da outra permanece
