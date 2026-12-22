# settlement Specification

## Purpose

Apura quem deve quanto a quem em uma verba compartilhada no período e permite registrar recebimentos que abatem os saldos.

## ADDED Requirements

### Requirement: Net balances and transfers per period
`GET /api/v1/envelopes/{envelopeId}/settlement?from=YYYY-MM-DD&to=YYYY-MM-DD` SHALL retornar, para cada participante `MEMBER`, `paid`, `fairShare` e `balance` (`paid − fairShare`), e a lista mínima de transferências (`from`, `to`, `amount`). A parte justa SHALL seguir o `splitMode` da verba. Apenas `EXPENSE` ativos no período contam; `DEPENDENT` MUST NOT entrar. A soma dos saldos SHALL ser `"0.00"`.

#### Scenario: Dois membros, divisão igualitária
- **GIVEN** `EQUAL`; A pagou `"300.00"` e B pagou `"100.00"` na verba
- **WHEN** A consulta o acerto do período
- **THEN** a parte justa de cada um é `"200.00"`, o saldo de A é `"100.00"`, o de B é `"-100.00"` e há uma transferência de B para A de `"100.00"`

#### Scenario: Divisão proporcional à renda
- **GIVEN** `INCOME_PROPORTIONAL`, rendas `"6000.00"` (A) e `"4000.00"` (B), consentimentos de uso, despesas totais `"500.00"` pagas só por B
- **WHEN** o acerto é consultado
- **THEN** a parte justa de A é `"300.00"`, a de B é `"200.00"` e A deve `"300.00"` a B

#### Scenario: Três membros
- **GIVEN** saldos `"+60.00"`, `"-20.00"` e `"-40.00"`
- **WHEN** as transferências são calculadas
- **THEN** há no máximo duas transferências e a soma recebida pelo credor é `"60.00"`

#### Scenario: Gasto excluído e pendente
- **GIVEN** um gasto removido logicamente e outro ainda pendente de aprovação
- **WHEN** o acerto é calculado
- **THEN** nenhum dos dois entra em `paid`

#### Scenario: Consentimento ausente no modo proporcional
- **GIVEN** `INCOME_PROPORTIONAL` e um `MEMBER` sem `useInSplit`
- **WHEN** o acerto é consultado
- **THEN** a API responde `409` com código `INCOME_CONSENT_MISSING`

#### Scenario: Dependente e terceiro
- **WHEN** um `DEPENDENT` ou um terceiro sem vínculo consulta o acerto
- **THEN** a API responde `403` (dependente) ou `403`/`404` (terceiro) sem dados

### Requirement: Receiver registers received payments
`POST /api/v1/envelopes/{envelopeId}/settlement/payments` com `{payerId, amount}` SHALL ser aceito só do credor (quem recebe), com valor positivo e duas casas. O pagamento SHALL abater o saldo de ambos nas consultas seguintes. Valor acima da dívida atual SHALL responder `400`.

#### Scenario: Credor registra recebimento
- **GIVEN** B deve `"100.00"` a A
- **WHEN** A registra `"40.00"` recebidos de B
- **THEN** a API responde `201` e o novo saldo de B é `"-60.00"`

#### Scenario: Devedor tenta registrar
- **GIVEN** B deve a A
- **WHEN** B tenta registrar o recebimento
- **THEN** a API responde `403` e nada é gravado

#### Scenario: Valor acima da dívida
- **GIVEN** B deve `"100.00"` a A
- **WHEN** A registra `"150.00"`
- **THEN** a API responde `400` com código `INVALID_REQUEST`

### Requirement: Payments offset the period consistently
O acerto SHALL abater todo recebimento registrado até o fim de `to` (inclusive os anteriores a `from`), e nunca os registrados depois. `POST .../settlement/payments` aceita `from` e `to` opcionais; sem eles vale o mês corrente, o período que os clientes exibem, e a dívida do pagador SHALL ser calculada pela mesma regra da consulta (mesmo período e mesma renda).

#### Scenario: Recebimento anterior ao período
- **GIVEN** B deve `"100.00"` no período e um recebimento de `"30.00"` foi registrado antes dele
- **WHEN** A consulta o acerto
- **THEN** o saldo de B é `"-70.00"`

#### Scenario: Recebimento de período passado
- **GIVEN** a dívida existe só em um mês passado
- **WHEN** A registra recebimento sem período
- **THEN** a API responde `403`
- **AND** com `from`/`to` do mês passado responde `201`

#### Scenario: Recebimentos sequenciais
- **GIVEN** B deve `"100.00"` em um período passado
- **WHEN** A registra `"60.00"` e depois mais `"60.00"` para o mesmo período
- **THEN** o primeiro responde `201` e o segundo `400`, porque a validação abate todos os recebimentos da verba

Efeito visível: um `GET` de período passado pode mostrar dívida que o `POST` recusa com `400`, porque o `POST` abate todos os recebimentos da verba e o `GET` só os registrados até o fim de `to`.
