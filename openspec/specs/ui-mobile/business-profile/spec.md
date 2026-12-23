# ui-mobile/business-profile Specification

## Purpose
Define como o Android apresenta o perfil de negócio, a separação PF/PJ, o faturamento do MEI e o DAS.

## Requirements

### Requirement: Android business area
O app Android SHALL oferecer uma área "Negócio" para ativar e configurar o perfil, registrar receitas, ver o faturamento contra o limite (com texto, não só cor, com a lei e a data) e marcar o DAS. A área MUST exibir que o app não substitui um contador.

#### Scenario: MEI near the limit
- **GIVEN** MEI com 85% do limite
- **WHEN** abre a área
- **THEN** vê percentual, restante, aviso de aproximação, fonte e o aviso do contador

#### Scenario: Autonomous
- **WHEN** um autônomo abre a área
- **THEN** vê receitas, sem limite nem DAS

### Requirement: Android context filter and alerts
Com perfil ativo, o app Android SHALL permitir escolher o contexto da verba, filtrar verbas e visão geral por Pessoal ou Negócio e ligar os avisos `MEI_LIMIT` e `DAS_DUE`. Sem perfil, nada disso aparece nas telas atuais.

#### Scenario: No profile
- **WHEN** um usuário sem perfil abre a visão geral
- **THEN** não há filtro nem campo de contexto

### Requirement: Android context change on existing envelopes
Com perfil ativo, a edição da verba no Android SHALL permitir ao proprietário trocar o contexto e mostrar o erro da API. "Sem categoria" e participantes MUST NOT ver o campo. Os totais somados no aparelho SHALL seguir `countsInPersonalBudget`.

#### Scenario: Move to business
- **WHEN** o proprietário edita a verba, escolhe Negócio e salva
- **THEN** a atualização envia o contexto `BUSINESS`
