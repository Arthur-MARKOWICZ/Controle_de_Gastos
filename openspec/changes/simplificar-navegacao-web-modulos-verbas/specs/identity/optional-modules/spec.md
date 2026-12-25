# identity/optional-modules Specification

## Purpose

Guarda na conta autenticada quais módulos opcionais da web (Carteira, Negócio, Agentes de IA) aparecem no menu. Os dados dos módulos não dependem destas flags.

## ADDED Requirements

### Requirement: Ler preferências de módulos opcionais
O sistema SHALL devolver `carteira`, `business` e `agents` do titular autenticado. Sem linha gravada, os três MUST ser `false` e a leitura MUST NOT criar linha. Titular e participante autenticados leem só a própria conta. Sem sessão MUST responder 401. Um terceiro não lê preferência alheia.

#### Scenario: Conta nova ou existente sem preferência
- **GIVEN** um usuário autenticado sem linha de preferência
- **WHEN** consulta `GET /api/v1/users/me/preferences`
- **THEN** a resposta traz `carteira`, `business` e `agents` iguais a `false`
- **AND** nenhuma linha é criada

#### Scenario: Sem sessão
- **WHEN** a consulta ocorre sem autenticação
- **THEN** a API responde 401

#### Scenario: Isolamento entre contas
- **GIVEN** Ana gravou `business` verdadeiro
- **WHEN** Bruno autenticado consulta as próprias preferências
- **THEN** Bruno recebe os três valores `false`
- **AND** um participante de verba de Ana não lê as preferências de Ana

### Requirement: Gravar preferências de módulos opcionais
O sistema SHALL substituir as três flags com `PUT /api/v1/users/me/preferences`. Campo ausente ou nulo MUST responder 400. Sem sessão MUST responder 401. A gravação MUST afetar só a conta autenticada. Ocultar um módulo MUST NOT apagar dados desse módulo.

#### Scenario: Ativar e desativar
- **GIVEN** um usuário autenticado
- **WHEN** grava `carteira` verdadeiro e os demais falsos
- **THEN** a leitura seguinte devolve esses valores

#### Scenario: Corpo inválido
- **WHEN** o PUT omite um dos três booleanos
- **THEN** a API responde 400
- **AND** a preferência anterior permanece
