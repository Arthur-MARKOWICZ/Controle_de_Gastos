# budget-split Specification

## Purpose
Divisão da renda disponível em percentuais que viram verbas, com confirmação atômica e divisão salva por pessoa.

## Requirements

### Requirement: Available income for splitting comes from the backend
A API SHALL devolver à pessoa autenticada, em `GET /api/v1/envelopes/budget-split`, a renda efetiva do mês corrente (America/Sao_Paulo), o valor disponível para dividir e a divisão salva, se houver. O disponível MUST ser a renda menos a alocação comprometida das próprias verbas do orçamento pessoal no mês, pela mesma regra usada para validar a criação de verbas, e nunca menor que "0.00". Renda extra MUST NOT entrar no cálculo.

#### Scenario: Owner without envelopes
- **GIVEN** renda "5000.00" e nenhuma verba
- **WHEN** a pessoa consulta
- **THEN** a renda é "5000.00" e o disponível é "5000.00"

#### Scenario: Owner with committed envelopes
- **GIVEN** renda "5000.00" e verbas-base somando "1800.00"
- **WHEN** a pessoa consulta
- **THEN** o disponível é "3200.00"

#### Scenario: Income not configured
- **WHEN** quem não cadastrou renda consulta
- **THEN** renda e disponível vêm nulos

#### Scenario: Shared envelope of another owner
- **GIVEN** a pessoa participa de uma verba de outro proprietário
- **WHEN** consulta
- **THEN** essa verba não reduz o disponível dela

#### Scenario: Unauthenticated request
- **WHEN** a consulta chega sem sessão
- **THEN** a API responde 401

### Requirement: Confirming a split creates the envelopes atomically
`POST /api/v1/envelopes/budget-split` SHALL receber o modelo, as partes (nome, tipo, alocação de patrimônio e percentual), as verbas revisadas (nome, tipo, alocação de patrimônio e valor) e o disponível visto pela pessoa, e criar todas as verbas e salvar a divisão numa única operação. Em qualquer recusa, nenhuma verba MUST ser criada e a divisão salva MUST NOT mudar. Verbas existentes MUST NOT ser alteradas nem arquivadas. As verbas criadas MUST ser pessoais, em BRL, do tipo `FIXED`, `LIMIT` ou `GOAL`.

#### Scenario: Confirmation of the 60/20/10/10 model
- **GIVEN** disponível "5000.00"
- **WHEN** a pessoa confirma verbas de "3000.00", "1000.00", "500.00" e "500.00"
- **THEN** a API responde 201 com as quatro verbas
- **AND** o não alocado passa a "0.00"

#### Scenario: Partial split leaves money unallocated
- **GIVEN** disponível "5000.00"
- **WHEN** a pessoa confirma partes somando 80% e verbas somando "4000.00"
- **THEN** as verbas são criadas e "1000.00" seguem não alocados

#### Scenario: Percentages above one hundred
- **WHEN** as partes somam 101%
- **THEN** a API responde 400 e nada é gravado

#### Scenario: Amounts above the available income
- **GIVEN** disponível "3200.00"
- **WHEN** as verbas somam "3200.01"
- **THEN** a API recusa com o mesmo erro de alocação acima da renda, informando o excesso "0.01"
- **AND** nada é gravado

#### Scenario: Available income changed meanwhile
- **GIVEN** a pessoa viu disponível "5000.00" e outra verba de "200.00" foi criada depois
- **WHEN** ela confirma informando "5000.00"
- **THEN** a API responde 409 com o código `BUDGET_SPLIT_STALE` e nada é gravado

#### Scenario: Repeated or concurrent confirmation
- **WHEN** a mesma confirmação é enviada duas vezes, inclusive ao mesmo tempo
- **THEN** as verbas são criadas uma única vez e a segunda resposta é 409

#### Scenario: Invalid envelope in the batch
- **WHEN** uma das verbas tem nome vazio, valor "0.00", mais de duas casas ou tipo não aceito
- **THEN** a API responde 400 e nenhuma das demais é criada

#### Scenario: Income not configured
- **WHEN** quem não cadastrou renda confirma
- **THEN** a API recusa e nada é gravado

### Requirement: Confirmed split is saved per person
A API SHALL guardar uma única divisão por pessoa (modelo e partes com percentual inteiro de 1 a 100), substituída a cada confirmação. Só a própria pessoa MUST ter acesso a ela. Editar ou arquivar verbas MUST NOT alterar a divisão salva, e a divisão salva MUST NOT alterar verbas.

#### Scenario: Reopening the flow
- **GIVEN** a pessoa confirmou o modelo 50/30/20 ajustado para 55/25/20
- **WHEN** consulta novamente
- **THEN** recebe o modelo e os percentuais 55, 25 e 20

#### Scenario: Participant and third party
- **WHEN** um participante de uma verba criada pela divisão, ou um terceiro, consulta a própria divisão
- **THEN** não recebe nenhum dado da divisão do proprietário
