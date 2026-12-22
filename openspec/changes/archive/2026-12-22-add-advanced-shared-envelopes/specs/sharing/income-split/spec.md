# income-split Specification

## Purpose

Define as regras de compartilhamento de uma verba e o cálculo da divisão do aporte mensal entre participantes, igualitária ou proporcional à renda.

## ADDED Requirements

### Requirement: Owner configures sharing rules
`PUT /api/v1/envelopes/{envelopeId}/sharing-rules` com `{splitMode, approvalThreshold}` SHALL ser permitido só ao proprietário. `splitMode` SHALL ser `EQUAL` ou `INCOME_PROPORTIONAL`; `approvalThreshold` SHALL ser string decimal positiva com duas casas ou nulo. Participante lê as regras via `GET` mas SHALL receber `403` no `PUT`; terceiro `403` ou `404`; sem sessão `401`.

#### Scenario: Dono define regras
- **GIVEN** a verba compartilhada de A
- **WHEN** A envia `splitMode=INCOME_PROPORTIONAL` e `approvalThreshold="200.00"`
- **THEN** a API responde `200` com as regras gravadas

#### Scenario: Participante tenta alterar
- **GIVEN** B é participante da verba de A
- **WHEN** B envia o `PUT` de regras
- **THEN** a API responde `403` e as regras não mudam

#### Scenario: Limite inválido
- **WHEN** A envia `approvalThreshold="0.00"`
- **THEN** a API responde `400` com código `INVALID_REQUEST`

### Requirement: Proportional split uses one common percentage
`GET /api/v1/envelopes/{envelopeId}/split?month=YYYY-MM` SHALL calcular, para participantes `MEMBER` (incluindo o proprietário), o percentual `meta / soma das rendas` e a parte de cada um como `percentual × renda`, em duas casas, com a soma exatamente igual à meta de aporte da verba (centavos restantes vão ao maior contribuinte). No modo `EQUAL` a parte SHALL ser a meta dividida igualmente pelo mesmo critério de soma exata. `DEPENDENT` MUST NOT entrar no cálculo.

#### Scenario: Divisão proporcional de dois membros
- **GIVEN** a verba de A com meta `"1000.00"` e `INCOME_PROPORTIONAL`; A com renda `"6000.00"` e B com `"4000.00"`, ambos com `useInSplit=true`
- **WHEN** A consulta a divisão do mês
- **THEN** o percentual é `10.00%`, a parte de A é `"600.00"` e a de B é `"400.00"`

#### Scenario: Soma exata com centavos
- **GIVEN** meta `"100.00"` e três membros de rendas que geram partes fracionadas
- **WHEN** a divisão é calculada
- **THEN** a soma das partes é exatamente `"100.00"`

#### Scenario: Divisão igualitária
- **GIVEN** meta `"1000.00"`, modo `EQUAL`, A e B `MEMBER`
- **WHEN** A consulta a divisão
- **THEN** cada parte é `"500.00"` sem exigir consentimento de renda

#### Scenario: Participante sem consentimento
- **GIVEN** modo `INCOME_PROPORTIONAL` e B sem `useInSplit`
- **WHEN** A consulta a divisão
- **THEN** a API responde `409` com código `INCOME_CONSENT_MISSING` listando B, sem nenhum valor de renda

#### Scenario: Dependente fora da divisão
- **GIVEN** C é `DEPENDENT` na verba de A
- **WHEN** A consulta a divisão
- **THEN** C não aparece nas partes

#### Scenario: Terceiro consulta
- **WHEN** D sem vínculo consulta a divisão da verba de A
- **THEN** a API responde `403` ou `404` sem dados

#### Scenario: Participante consulta
- **GIVEN** B é `MEMBER` da verba de A
- **WHEN** B consulta a divisão
- **THEN** a API responde `200` com as partes, e a renda de A só aparece se A consentiu a exibição
