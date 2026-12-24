# ui-mobile/account-deletion Specification

## Purpose
Expõe na tela Mais do Android o fluxo de exclusão definitiva da conta, com confirmação explícita e reautenticação por senha ou login social.

## Requirements

### Requirement: Exclusão de conta na tela Mais
O Android SHALL oferecer na tela **Mais**, junto ao cartão de cópia de dados, a exclusão da conta. Antes de confirmar, MUST mostrar aviso fixo de irreversibilidade, exclusão dos dados do titular e manutenção/anonimização de acertos em verbas compartilhadas de terceiros. A confirmação MUST exigir a digitação da palavra `EXCLUIR`.

#### Scenario: Aviso antes da confirmação
- **WHEN** o titular abre o fluxo de exclusão
- **THEN** vê o aviso de irreversibilidade e de acertos em verbas de terceiros
- **AND** a ação de exclusão permanece indisponível até digitar `EXCLUIR`

#### Scenario: Conta com senha
- **GIVEN** `hasPassword` verdadeiro
- **WHEN** o titular digita `EXCLUIR` e a senha correta
- **THEN** o app chama `DELETE /api/v1/privacy/account` com `password`
- **AND** após `204` limpa a sessão local e volta à tela de login

#### Scenario: Conta só social
- **GIVEN** `hasPassword` falso e um provedor vinculado
- **WHEN** o titular reautentica no navegador do sistema e confirma com `EXCLUIR`
- **THEN** o app chama a exclusão com `reauthToken`
- **AND** após `204` limpa a sessão local e volta à tela de login

#### Scenario: Falha ao resgatar o código de reauth
- **WHEN** o App Link traz `reauthCode` e o resgate falha
- **THEN** o app mostra erro e permite reautenticar de novo

#### Scenario: reauthToken expirado na exclusão
- **GIVEN** a conta só social já tinha um `reauthToken`
- **WHEN** a exclusão falha
- **THEN** o token é descartado e os botões de reautenticação voltam a aparecer
