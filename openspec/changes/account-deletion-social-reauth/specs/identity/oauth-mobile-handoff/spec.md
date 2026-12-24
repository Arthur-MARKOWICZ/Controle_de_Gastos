# Spec Delta

## ADDED Requirements

### Requirement: Handoff mobile de reautenticação
`POST /api/v1/auth/oauth/mobile-reauth-handoff` SHALL exigir sessão autenticada, aceitar um `reauthCode` válido, não expirado e não consumido, vinculado ao mesmo titular e à mesma sessão, e responder `200` com `reauthToken` e `expiresIn`. O endpoint MUST NOT emitir nova sessão.

#### Scenario: Código de reauth válido
- **GIVEN** um `reauthCode` emitido há instantes para o titular A na sessão S
- **WHEN** o app autenticado em S envia o código
- **THEN** a API responde `200` com `reauthToken` e sem `accessToken` de sessão nova

#### Scenario: Código de login usado no handoff de reauth
- **WHEN** o app envia um código de handoff de login
- **THEN** a API recusa e não emite `reauthToken`

#### Scenario: Sessão diferente
- **WHEN** o código foi emitido para outra sessão do mesmo titular
- **THEN** a API responde `401` e não emite `reauthToken`
