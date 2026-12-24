# email-verification Specification

## Purpose

Permite confirmar o e-mail pela Web e pedir um novo link.

## Requirements

### Requirement: Confirmation page
A Web SHALL concluir a confirmação a partir do link, pedindo login antes quando não há sessão, sem perder o link durante o login.

#### Scenario: Link aberto sem sessão
- **WHEN** o usuário abre o link deslogado e entra na conta
- **THEN** a confirmação é concluída e exibida

#### Scenario: Link recusado
- **WHEN** a API recusa o token
- **THEN** a tela explica e oferece o reenvio

### Requirement: Verification status in security settings
A tela de segurança SHALL mostrar quando o e-mail não está verificado e oferecer o reenvio do link.

#### Scenario: Conta não verificada
- **WHEN** uma conta não verificada abre a tela de segurança
- **THEN** vê o aviso e o botão de reenvio

#### Scenario: Conta verificada
- **WHEN** uma conta verificada abre a tela de segurança
- **THEN** não vê o aviso
