# income-consent Specification

## Purpose

Garante que a renda de um participante só seja usada na divisão ou exibida a outros com consentimento explícito, separado e revogável dele (LGPD).

## Requirements

### Requirement: Consent is given only by the income holder
`PUT /api/v1/envelopes/{envelopeId}/participants/me/income-consent` com `{useInSplit, showAmount}` SHALL ser aceito apenas do próprio participante ou proprietário sobre a própria renda. Ninguém SHALL consentir em nome de outra pessoa. `showAmount=true` com `useInSplit=false` SHALL responder `400`. Sem sessão `401`; terceiro sem vínculo `403` ou `404`.

#### Scenario: Participante consente o uso
- **GIVEN** B é participante `MEMBER` da verba de A, sem consentimento
- **WHEN** B envia `useInSplit=true` e `showAmount=false`
- **THEN** a API responde `200` e registra o consentimento com data

#### Scenario: Dono tenta consentir pelo participante
- **GIVEN** B é participante da verba de A
- **WHEN** A tenta alterar o consentimento de B
- **THEN** a API não oferece esse caminho e B permanece sem consentimento

#### Scenario: Leitura do próprio consentimento
- **GIVEN** B (ou o proprietário) consentiu o uso e a exibição
- **WHEN** consulta `GET /api/v1/envelopes/{id}/participants/me/income-consent`
- **THEN** a API responde `200` com `useInSplit` e `showAmount` vigentes (ambos `false` se nunca consentiu)
- **THEN** terceiro recebe `403`/`404` e sem sessão `401`

#### Scenario: Exibir sem usar
- **WHEN** B envia `useInSplit=false` e `showAmount=true`
- **THEN** a API responde `400` com código `INVALID_REQUEST`

### Requirement: Income is shown only with display consent
A renda de um titular SHALL ser retornada a outro participante apenas se `showAmount=true` estiver vigente; caso contrário MUST NOT aparecer em nenhuma resposta, log ou evento. Revogar o consentimento SHALL valer imediatamente.

#### Scenario: Renda oculta sem consentimento de exibição
- **GIVEN** B consentiu `useInSplit=true` e `showAmount=false`
- **WHEN** A consulta a divisão
- **THEN** a resposta traz percentual e parte de B, sem a renda de B

#### Scenario: Renda exibida com consentimento
- **GIVEN** B consentiu `showAmount=true`
- **WHEN** A consulta a divisão
- **THEN** a resposta inclui a renda de B como string decimal com duas casas

#### Scenario: Revogação
- **GIVEN** B tinha `showAmount=true`
- **WHEN** B envia `showAmount=false`
- **THEN** a consulta seguinte de A não traz mais a renda de B

#### Scenario: Remoção do participante
- **WHEN** A remove B da verba
- **THEN** os consentimentos de B naquela verba deixam de existir
