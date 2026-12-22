# Spec Delta

## MODIFIED Requirements

### Requirement: Authenticated window chrome
A janela autenticada SHALL unificar titlebar e navegação lateral. A navegação MUST oferecer Visão geral, Verbas e Assinaturas, com indicação da tela atual.
Tema e saída de conta MUST permanecer acessíveis sem destinos fora deste corte.

#### Scenario: Owner sees first-cut navigation
- **GIVEN** um titular autenticado
- **WHEN** a área autenticada abre
- **THEN** a navegação lista Visão geral, Verbas e Assinaturas
- **AND** a tela atual é anunciada ao usuário

#### Scenario: Participant uses the same destinations
- **GIVEN** um usuário autenticado apenas como participante de verbas
- **WHEN** a área autenticada abre
- **THEN** a navegação lista os mesmos destinos
