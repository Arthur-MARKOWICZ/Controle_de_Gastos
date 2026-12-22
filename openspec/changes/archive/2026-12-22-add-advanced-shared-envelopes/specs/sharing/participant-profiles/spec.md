# participant-profiles Specification

## Purpose

Define perfis de participante com permissões diferentes, incluindo o dependente com mesada e limite próprios que só registra gastos.

## ADDED Requirements

### Requirement: Owner sets the participant profile
`PUT /api/v1/envelopes/{envelopeId}/participants/{userId}/profile` com `{profile, approvalLimit, monthlyAllowance}` SHALL ser permitido só ao proprietário. `profile` SHALL ser `MEMBER` (padrão) ou `DEPENDENT`; limite e mesada SHALL ser strings decimais positivas ou nulas. Participante recebe `403`; terceiro `403` ou `404`; sem sessão `401`.

#### Scenario: Dono cria dependente
- **GIVEN** C participa da verba de A
- **WHEN** A define C como `DEPENDENT` com `monthlyAllowance="150.00"` e `approvalLimit="50.00"`
- **THEN** a API responde `200` com o perfil gravado

#### Scenario: Participante tenta mudar o próprio perfil
- **WHEN** C tenta se tornar `MEMBER`
- **THEN** a API responde `403`

### Requirement: Dependent sees and does only what is allowed
`DEPENDENT` SHALL registrar apenas `EXPENSE`, listar somente os próprios lançamentos e pendências e NÃO SHALL ver saldo da verba, outros participantes, divisão, acerto, rendas ou lançamentos de terceiros; tentativa de acessar esses recursos SHALL responder `403`. Aporte e gestão SHALL continuar exclusivos do proprietário.

#### Scenario: Dependente lista lançamentos
- **GIVEN** A, B e C lançaram gastos; C é `DEPENDENT`
- **WHEN** C lista os lançamentos da verba
- **THEN** só os de C aparecem

#### Scenario: Dependente consulta divisão
- **WHEN** C consulta a divisão ou o acerto
- **THEN** a API responde `403`

#### Scenario: Dependente tenta aportar
- **WHEN** C tenta registrar `CONTRIBUTION`
- **THEN** a API responde `403`

#### Scenario: Membro mantém o acesso atual
- **GIVEN** B é `MEMBER`
- **WHEN** B lista os lançamentos
- **THEN** vê todos os lançamentos da verba

#### Scenario: Remoção
- **WHEN** A remove C
- **THEN** C não acessa mais a verba nem seus pendentes

### Requirement: Dependent never receives balances
As respostas de resumo, listagem e detalhe de verbas e o resumo do histórico SHALL NOT expor saldo, valor-base, metas nem progresso de uma verba em que o usuário é `DEPENDENT`: valores saem `"0.00"`, metas saem nulas, a verba fica fora dos totais alocado e acumulado, e a resposta traz `participantProfile`.

#### Scenario: Dependente consulta os resumos
- **GIVEN** C é `DEPENDENT` na verba de A com base `"1000.00"`
- **WHEN** C consulta o resumo, a listagem, o detalhe e o resumo do histórico
- **THEN** nenhuma resposta traz o saldo nem o valor-base da verba

#### Scenario: Dependente em regras e aprovações
- **WHEN** C consulta ou altera as regras da verba
- **THEN** a API responde `403`
- **AND** C lista só os próprios pendentes e recebe `403` ao tentar decidir

#### Scenario: Dependente nos relatórios
- **WHEN** C consulta os relatórios de limites, metas, ritmo de gasto e gastos por natureza
- **THEN** as verbas em que C é `DEPENDENT` não aparecem, e nenhum valor-base, saldo ou meta delas é devolvido
- **AND** `expenses-by-purpose` também deixa de contar essas verbas, inclusive os gastos do próprio C nelas

#### Scenario: Resumo do histórico do dependente
- **WHEN** C consulta o resumo do histórico
- **THEN** `consumption` e os totais por natureza continuam trazendo os gastos do próprio C
- **AND** só o saldo acumulado e o alocado pulam as verbas em que C é `DEPENDENT`
