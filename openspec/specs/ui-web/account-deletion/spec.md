# ui-web/account-deletion Specification

## Purpose
Expõe na página `/configuracoes` o fluxo de exclusão definitiva da conta, com confirmação explícita e reautenticação por senha ou login social.

## Requirements

### Requirement: Exclusão de conta em Configurações
A Web SHALL oferecer em `/configuracoes`, junto ao painel de cópia de dados, a exclusão da conta. Antes de confirmar, MUST mostrar aviso fixo de irreversibilidade, exclusão dos dados do titular e manutenção/anonimização de acertos (`settlement_payment`) em verbas compartilhadas de terceiros. A confirmação MUST exigir a digitação da palavra `EXCLUIR`.

#### Scenario: Aviso antes da confirmação
- **WHEN** o titular abre o fluxo de exclusão
- **THEN** vê o aviso de irreversibilidade e de acertos em verbas de terceiros
- **AND** o botão de exclusão permanece indisponível até digitar `EXCLUIR`

#### Scenario: Conta com senha
- **GIVEN** `hasPassword` verdadeiro
- **WHEN** o titular digita `EXCLUIR` e a senha correta
- **THEN** a Web chama `DELETE /api/v1/privacy/account` com `password`
- **AND** após `204` limpa a sessão e redireciona para a tela deslogada

#### Scenario: Conta só social
- **GIVEN** `hasPassword` falso e um provedor vinculado
- **WHEN** o titular reautentica no provedor e confirma com `EXCLUIR`
- **THEN** a Web chama a exclusão com `reauthToken`
- **AND** após `204` limpa a sessão e redireciona para a tela deslogada

#### Scenario: Palavra de confirmação incorreta
- **WHEN** o titular digita qualquer texto diferente de `EXCLUIR`
- **THEN** a exclusão não é enviada

#### Scenario: Falha de reautenticação
- **WHEN** o callback devolve `reauthError=oauth_failed`
- **THEN** a página mostra que a reautenticação falhou e permite tentar de novo

#### Scenario: reauthToken expirado na exclusão
- **GIVEN** a conta só social já tinha um `reauthToken`
- **WHEN** a exclusão falha
- **THEN** o token é descartado e os botões de reautenticação voltam a aparecer
