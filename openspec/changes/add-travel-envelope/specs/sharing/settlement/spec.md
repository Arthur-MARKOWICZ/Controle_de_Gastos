# Spec Delta

## ADDED Requirements

### Requirement: Travel settlement covers the whole trip
Em verba `TRAVEL`, `from` e `to` SHALL ser opcionais na consulta do acerto. Sem os dois, o acerto MUST considerar todos os gastos ativos e todos os recebimentos da viagem. Informar só um deles MUST responder `400`, na consulta e no registro de recebimento. Nos demais propósitos, os dois continuam obrigatórios.

#### Scenario: Viagem que cruza meses
- **GIVEN** uma viagem em `EUR` com A, B e C `MEMBER`, em que A pagou `"600.00"` em janeiro, B `"250.00"` e C `"50.00"` em fevereiro
- **WHEN** A consulta o acerto sem período
- **THEN** a parte justa de cada um é `"300.00"`, os saldos são `"300.00"`, `"-50.00"` e `"-250.00"`
- **AND** há uma transferência de B para A de `"50.00"` e uma de C para A de `"250.00"`

#### Scenario: Só uma das datas
- **WHEN** o acerto da viagem é pedido só com `from`
- **THEN** a API responde `400`

#### Scenario: Outro propósito sem período
- **WHEN** o acerto de uma verba `LIMIT` é pedido sem `from` e `to`
- **THEN** a API responde `400`

#### Scenario: Dependente e terceiro
- **WHEN** um `DEPENDENT` ou um terceiro consulta o acerto da viagem
- **THEN** a API responde `403` (dependente) ou `403`/`404` (terceiro) sem dados

### Requirement: Settlement informs the currency
A resposta do acerto e a do registro de recebimento SHALL trazer `currency`, a moeda da verba, válida para todos os valores da resposta. O recebimento MUST ser registrado nessa moeda, sem conversão.

#### Scenario: Viagem em euro
- **GIVEN** uma viagem em `EUR`
- **WHEN** um membro consulta o acerto
- **THEN** a resposta traz `currency` `EUR`

#### Scenario: Verba comum
- **WHEN** um membro consulta o acerto de uma verba `LIMIT`
- **THEN** a resposta traz `currency` `BRL`

## MODIFIED Requirements

### Requirement: Payments offset the period consistently
O acerto SHALL abater todo recebimento registrado até o fim de `to` (inclusive os anteriores a `from`), e nunca os registrados depois. `POST .../settlement/payments` aceita `from` e `to` opcionais; sem eles vale o mês corrente, o período que os clientes exibem, ou, em verba `TRAVEL`, a viagem inteira, e a dívida do pagador SHALL ser calculada pela mesma regra da consulta (mesmo período e mesma renda).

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

#### Scenario: Viagem sem período
- **GIVEN** uma viagem em que B deve `"100.00"` por gastos de meses diferentes
- **WHEN** A registra `"100.00"` recebidos de B sem informar período
- **THEN** a API responde `201` e o saldo de B na viagem inteira é `"0.00"`

Efeito visível: um `GET` de período passado pode mostrar dívida que o `POST` recusa com `400`, porque o `POST` abate todos os recebimentos da verba e o `GET` só os registrados até o fim de `to`.
