# Spec Delta

## Purpose

Permite acompanhar os gastos de uma viagem em uma verba própria, com planejamento opcional, moeda única escolhida pela pessoa e total acumulado, sem depender da renda mensal.

## ADDED Requirements

### Requirement: Create a travel envelope
`POST /api/v1/envelopes` com `purpose=TRAVEL` SHALL criar uma viagem com `name` e, opcionalmente, `currency`, `plannedAmount`, `startDate` e `endDate`. Sem `currency`, vale `BRL`. A pessoa autenticada MUST ser a proprietária. `baseAmount`, `targetAmount`, `targetMonth`, campos de gasto anual e `wealthAllocation=true` MUST resultar em `400`.

#### Scenario: Viagem só com nome
- **WHEN** a pessoa cria a viagem "Bahia" informando só o nome
- **THEN** a API responde `201` com `purpose` `TRAVEL`, `currency` `BRL` e `plannedAmount` nulo

#### Scenario: Viagem completa
- **WHEN** a pessoa cria "Europa" com `currency` `EUR`, `plannedAmount` `"1500.00"` em `EUR`, início 2027-01-20 e fim 2027-02-05
- **THEN** a API responde `201` com esses dados

#### Scenario: Campo de outro propósito
- **WHEN** a pessoa cria uma viagem com `baseAmount` `"100.00"` ou `wealthAllocation` verdadeiro
- **THEN** a API responde `400` e nada é criado

#### Scenario: Sem sessão
- **WHEN** a criação é pedida sem sessão válida
- **THEN** a API responde `401`

### Requirement: Planned amount is optional and has no cap
`plannedAmount` SHALL ser opcional e, se informado, positivo, com duas casas e na moeda da viagem. A API MUST NOT impor teto além do limite de dígitos do contrato monetário. O proprietário SHALL poder definir, alterar ou remover o planejado a qualquer momento enquanto a viagem estiver ativa.

#### Scenario: Planejado maior que a renda
- **GIVEN** renda mensal `"5000.00"`
- **WHEN** a pessoa cria uma viagem em `BRL` com `plannedAmount` `"80000.00"`
- **THEN** a API responde `201`

#### Scenario: Remover o planejado
- **GIVEN** uma viagem com `plannedAmount` `"1500.00"`
- **WHEN** o proprietário envia `plannedAmount` nulo
- **THEN** a viagem fica sem planejado e os gastos permanecem

#### Scenario: Valor inválido
- **WHEN** `plannedAmount` é `"0.00"`, negativo, tem três casas ou vem em moeda diferente da viagem
- **THEN** a API responde `400`

### Requirement: Spending may exceed the plan
Um gasto em viagem MUST NOT ser recusado por ultrapassar o planejado. A resposta da viagem SHALL trazer `spentAmount` e, havendo planejado, `remainingAmount` (nunca negativo) e `exceededAmount`. Sem planejado, esses dois campos são nulos e `isNegative` é falso.

#### Scenario: Passou do planejado
- **GIVEN** a viagem "Europa" em `EUR` com planejado `"1500.00"` e gastos de `"1450.00"`
- **WHEN** a pessoa registra um gasto de `"270.00"`
- **THEN** o gasto é aceito
- **AND** a viagem mostra `spentAmount` `"1720.00"`, `remainingAmount` `"0.00"`, `exceededAmount` `"220.00"` e `isNegative` verdadeiro

#### Scenario: Sem planejado
- **GIVEN** a viagem "Bahia" sem planejado
- **WHEN** a pessoa registra gastos que somam `"2300.00"`
- **THEN** `spentAmount` é `"2300.00"`, `remainingAmount` e `exceededAmount` são nulos e `isNegative` é falso

### Requirement: Spent total accumulates for the whole trip
`spentAmount` SHALL somar todos os gastos ativos da viagem, sem reiniciar na virada do mês e independentemente do mês consultado, da data de criação da verba e das datas da viagem. Gastos excluídos ou pendentes de aprovação MUST NOT contar.

#### Scenario: Viagem que cruza meses
- **GIVEN** gastos de `"800.00"` em janeiro e `"500.00"` em fevereiro
- **WHEN** a pessoa consulta fevereiro
- **THEN** `spentAmount` é `"1300.00"`

#### Scenario: Passagem comprada antes
- **GIVEN** uma viagem criada em janeiro com início em 2027-01-20
- **WHEN** a pessoa registra um gasto de `"900.00"` com data de 2026-12-10
- **THEN** o gasto é aceito e entra em `spentAmount`

#### Scenario: Excluído e pendente
- **GIVEN** um gasto ativo de `"100.00"`, um excluído de `"50.00"` e um pendente de `"70.00"`
- **WHEN** a viagem é consultada
- **THEN** `spentAmount` é `"100.00"`

### Requirement: Travel dates are informative
`startDate` e `endDate` SHALL ser datas civis opcionais e independentes. Quando ambas existem, `endDate` MUST NOT ser anterior a `startDate`. As datas MUST NOT restringir lançamentos nem arquivar a viagem.

#### Scenario: Fim antes do início
- **WHEN** a pessoa informa início 2027-02-05 e fim 2027-01-20
- **THEN** a API responde `400`

#### Scenario: Gasto depois do fim
- **GIVEN** uma viagem encerrada em 2027-02-05 pela data
- **WHEN** a pessoa registra um gasto em 2027-02-08
- **THEN** o gasto é aceito e a viagem continua ativa

### Requirement: Supported currencies
A moeda SHALL ser um código ISO 4217 de uma lista fechada de moedas com duas casas decimais: `BRL`, `USD`, `EUR`, `GBP`, `ARS`, `UYU`, `PEN`, `COP`, `MXN`, `BOB`, `CAD`, `AUD` e `CHF`. Código fora da lista MUST resultar em `400`. Verbas de outros propósitos MUST permanecer em `BRL`.

#### Scenario: Moeda fora da lista
- **WHEN** a pessoa cria uma viagem com `currency` `JPY` ou `XXX`
- **THEN** a API responde `400` com a mensagem de moeda não suportada

#### Scenario: Moeda em outro propósito
- **WHEN** a pessoa cria uma verba `LIMIT` com `currency` `USD`
- **THEN** a API responde `400`

### Requirement: Currency is locked after the first entry
O proprietário SHALL poder trocar a moeda só enquanto a viagem nunca teve lançamento, contando os excluídos, nem pedido de gasto, em qualquer situação. Depois disso, a troca MUST responder `409` com código `CURRENCY_LOCKED`. A regra MUST valer também com pedidos simultâneos.

#### Scenario: Troca antes do primeiro gasto
- **GIVEN** uma viagem em `USD` sem planejado e sem lançamentos
- **WHEN** o proprietário troca para `EUR`
- **THEN** a moeda passa a ser `EUR`

#### Scenario: Troca com planejado
- **GIVEN** uma viagem em `USD` com planejado `"1000.00"` e sem lançamentos
- **WHEN** o proprietário envia só `currency` `EUR`
- **THEN** a API responde `400`, pedindo o novo planejado ou a remoção dele na mesma alteração

#### Scenario: Troca com limites definidos
- **GIVEN** uma viagem em `COP` sem lançamentos, com limite de aprovação `"500000.00"`, ou com limite ou mesada de participante
- **WHEN** o proprietário tenta trocar para `USD`
- **THEN** a API responde `400`, pedindo a remoção desses valores antes, e nada muda

#### Scenario: Troca depois de um gasto
- **GIVEN** uma viagem em `USD` com um gasto ativo ou excluído, ou com um pedido de gasto pendente, aprovado ou rejeitado
- **WHEN** o proprietário tenta trocar para `EUR`
- **THEN** a API responde `409` com código `CURRENCY_LOCKED`

#### Scenario: Gasto e troca simultâneos
- **WHEN** a troca de moeda e o primeiro gasto chegam ao mesmo tempo
- **THEN** só uma das operações é aceita e nenhum gasto muda de moeda

### Requirement: Currency lock is visible
A resposta da viagem SHALL trazer `currencyLocked`, verdadeiro quando a troca de moeda seria recusada, para o cliente não depender do erro. Gasto que saiu da viagem para outra verba também conta como lançamento da viagem. Para `DEPENDENT`, o campo é nulo.

#### Scenario: Só com gasto excluído
- **GIVEN** uma viagem cujo único gasto foi excluído
- **WHEN** o proprietário a consulta
- **THEN** `spentAmount` é `"0.00"` e `currencyLocked` é verdadeiro

#### Scenario: Viagem nova
- **WHEN** o proprietário consulta uma viagem sem lançamentos nem pedidos de gasto
- **THEN** `currencyLocked` é falso

### Requirement: Entry currency matches the envelope
Lançamento criado ou editado SHALL ser aceito só quando a moeda enviada é a da verba. Moeda diferente MUST responder `400` com código `CURRENCY_MISMATCH`. Mover um gasto entre verbas de moedas diferentes MUST ser recusado com o mesmo código, sem conversão.

#### Scenario: Cliente antigo envia BRL
- **GIVEN** uma viagem em `EUR`
- **WHEN** um gasto de `"50.00"` é enviado com `currency` `BRL`
- **THEN** a API responde `400` com código `CURRENCY_MISMATCH` e nada é gravado

#### Scenario: Mover entre moedas
- **GIVEN** um gasto de `"50.00"` em uma viagem em `EUR`
- **WHEN** o autor tenta movê-lo para uma verba em `BRL`
- **THEN** a API responde `400` com código `CURRENCY_MISMATCH` e o gasto não muda

#### Scenario: Mover na mesma moeda
- **GIVEN** um gasto em uma viagem em `BRL`
- **WHEN** o autor o move para uma verba `LIMIT` do mesmo proprietário
- **THEN** o gasto é movido

### Requirement: Travel is independent from monthly income
Viagem SHALL ficar fora do valor alocado, do valor não alocado, do percentual de uso da renda, do saldo acumulado e da projeção de saldo. Criar, planejar ou gastar em viagem MUST NOT ser validado contra a renda. Gastos de viagem em `BRL` SHALL entrar nos totais de gastos do período, como qualquer gasto.

#### Scenario: Não alocado não muda
- **GIVEN** renda `"5000.00"`, bases `"4000.00"` e não alocado `"1000.00"`
- **WHEN** a pessoa cria uma viagem em `BRL` com planejado `"3000.00"` e gasta `"800.00"`
- **THEN** o não alocado do mês continua `"1000.00"`

#### Scenario: Sem renda cadastrada
- **GIVEN** uma pessoa sem renda mensal
- **WHEN** ela cria uma viagem e registra um gasto
- **THEN** as duas operações são aceitas

#### Scenario: Total de gastos do período
- **GIVEN** gastos de `"1000.00"` em outras verbas e `"800.00"` em uma viagem em `BRL` no período
- **WHEN** o resumo do período é consultado
- **THEN** o total de gastos é `"1800.00"`

### Requirement: Totals never mix currencies
Nenhum total SHALL somar moedas diferentes. Totais em `BRL` MUST ignorar viagens em outra moeda. O resumo do histórico (`GET /api/v1/history/summary`) SHALL trazer `foreignTotals`, com a soma dos gastos do período por moeda estrangeira, em ordem de código, e lista vazia quando não houver.

#### Scenario: Duas viagens e verbas comuns
- **GIVEN** no período, gastos de `"1000.00"` em `BRL`, `"200.00"` em `EUR` e `"90.00"` em `USD`
- **WHEN** o resumo do período é consultado
- **THEN** o total de gastos é `"1000.00"` em `BRL`
- **AND** `foreignTotals` traz `EUR` `"200.00"` e `USD` `"90.00"`

#### Scenario: Relatório de gastos por tipo
- **GIVEN** uma viagem em `BRL` e outra em `EUR` com gastos no período
- **WHEN** o relatório de gastos por tipo é gerado
- **THEN** a viagem em `BRL` aparece e a viagem em `EUR` não entra nas colunas em reais

### Requirement: Travel purpose and entries are restricted
Uma viagem SHALL aceitar só lançamentos `EXPENSE`; aporte MUST responder `400`. Uma verba existente MUST NOT virar viagem, nem uma viagem virar outro propósito.

#### Scenario: Aporte em viagem
- **WHEN** o proprietário registra uma `CONTRIBUTION` em uma viagem
- **THEN** a API responde `400` e nada é gravado

#### Scenario: Troca de propósito
- **WHEN** o proprietário altera uma viagem para `LIMIT`, ou uma `LIMIT` para `TRAVEL`
- **THEN** a API responde `400` e o propósito não muda

### Requirement: Travel authorization
Só o proprietário SHALL editar e arquivar a viagem. Participante `MEMBER` vê planejado e total e registra gastos. Participante `DEPENDENT` registra gastos e vê a moeda, mas MUST NOT receber planejado nem totais. Terceiro MUST NOT descobrir que a viagem existe.

#### Scenario: Participante
- **GIVEN** B é `MEMBER` da viagem de A
- **WHEN** B consulta a viagem e tenta alterar o planejado
- **THEN** a consulta traz planejado e total, e a alteração responde `403`

#### Scenario: Dependente
- **GIVEN** C é `DEPENDENT` na viagem de A em `EUR`
- **WHEN** C consulta a viagem
- **THEN** recebe `currency` `EUR`, com `plannedAmount`, `spentAmount`, `remainingAmount` e `exceededAmount` nulos

#### Scenario: Terceiro
- **WHEN** D, sem vínculo, consulta, edita, arquiva ou registra gasto na viagem de A
- **THEN** a API responde `404`

### Requirement: Archiving ends the trip
Arquivar uma viagem SHALL encerrar novos lançamentos e preservar gastos, moeda e totais no histórico e nos relatórios.

#### Scenario: Viagem arquivada
- **GIVEN** uma viagem em `EUR` com gastos de `"1720.00"`
- **WHEN** o proprietário a arquiva
- **THEN** novos gastos são recusados
- **AND** os gastos antigos continuam no histórico em `EUR`
