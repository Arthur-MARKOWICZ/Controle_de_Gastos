# ui-web/business-profile Specification

## Purpose
Define como a web apresenta o perfil de negócio, a separação PF/PJ, o faturamento do MEI e o DAS.

## Requirements

### Requirement: Web business area
A web SHALL oferecer uma área "Negócio" para ativar e configurar o perfil, registrar receitas, ver o faturamento contra o limite (com texto, não só cor, com a lei e a data) e marcar o DAS. A área MUST exibir que o app não substitui um contador.

#### Scenario: MEI near the limit
- **GIVEN** MEI com 85% do limite
- **WHEN** abre a área
- **THEN** vê percentual, restante, aviso de aproximação, fonte e o aviso do contador

#### Scenario: Autonomous
- **WHEN** um autônomo abre a área
- **THEN** vê receitas, sem limite nem DAS

### Requirement: Web context filter and alerts
Com perfil ativo, a web SHALL permitir escolher o contexto da verba, filtrar verbas e visão geral por Pessoal ou Negócio e ligar os avisos `MEI_LIMIT` e `DAS_DUE`. Sem perfil, nada disso aparece nas telas atuais.

#### Scenario: No profile
- **WHEN** um usuário sem perfil abre a visão geral
- **THEN** não há filtro nem campo de contexto

### Requirement: Web context change on existing envelopes
Com perfil ativo, a web SHALL oferecer no menu da verba do proprietário mover entre Pessoal e Negócio e mostrar o erro da API quando recusar. "Sem categoria" e participantes MUST NOT ver a opção. Os totais somados na tela SHALL seguir `countsInPersonalBudget`.

#### Scenario: Refused by income
- **WHEN** o proprietário move para Pessoal uma verba que não cabe na renda
- **THEN** o card mostra que falta renda e a verba continua no negócio
