# cdb-positions Specification

## Purpose

Permite que o titular registre à mão posições de CDB prefixado e veja o saldo
estimado pelo rendimento contratado, separado do orçamento de verbas.

## Requirements

### Requirement: Titular registers a prefixed CDB position
A API SHALL permitir ao titular autenticado cadastrar um CDB com principal em
BRL, indexador, data de início e data de vencimento. O indexador `indexer` é
`PREFIXED` ou `CDI`; se ausente, MUST valer `PREFIXED`. No `PREFIXED` o
titular envia `annualRate`; no `CDI`, `cdiPercent`. Enviar o campo do outro
indexador, ou um indexador desconhecido, MUST resultar em 400. A resposta 201
MUST trazer o identificador e o `estimatedValue` calculado na data atual em
America/Sao_Paulo. Cada cadastro é uma posição própria.

#### Scenario: Titular registers a CDB
- **GIVEN** a data atual 2026-11-26 em America/Sao_Paulo
- **WHEN** ele cadastra principal "10000.00", taxa "0.1250", início 2025-11-26 e vencimento 2027-11-26, sem `indexer`
- **THEN** a API responde 201 com `indexer` "PREFIXED", `cdiPercent` nulo e esses campos, e um `estimatedValue` igual a principal × (1 + 0.1250) ^ (365/365), arredondado a duas casas com HALF_EVEN ("11250.00")

#### Scenario: Titular registers a CDI CDB
- **GIVEN** a data atual 2026-11-26 em America/Sao_Paulo
- **WHEN** ele cadastra principal "10000.00", `indexer` "CDI", `cdiPercent` "110.00", início 2026-09-17 e vencimento 2027-09-17
- **THEN** a API responde 201 com `indexer` "CDI", `cdiPercent` "110.00", `annualRate` nulo e `estimatedValue` "10265.98"

#### Scenario: Second CDB creates another position
- **GIVEN** o titular já tem um CDB
- **WHEN** ele cadastra outro CDB
- **THEN** a API responde 201 com um novo identificador e a listagem passa a ter duas posições

#### Scenario: Registering a CDB does not touch the budget
- **GIVEN** um titular com verbas e lançamentos
- **WHEN** ele cadastra um CDB
- **THEN** nenhum lançamento é criado e nenhum saldo de verba muda

#### Scenario: Field of the other indexer is rejected
- **WHEN** o titular envia `indexer` "CDI" com `annualRate` "0.1250", ou `indexer` "PREFIXED" com `cdiPercent` "100.00", ou `indexer` "IPCA"
- **THEN** a API responde 400 sem criar a posição

### Requirement: Annual rate is a positive decimal with four places
Nos CDBs `PREFIXED`, a taxa anual MUST ser enviada e devolvida como string
decimal positiva com exatamente quatro casas (`0.1250` equivale a 12,50% a.a.).
A API MUST NOT aceitar percentual (`12.50`), escala diferente de quatro casas,
zero ou valor negativo. Nos CDBs `CDI`, `annualRate` MUST ser devolvido nulo.

#### Scenario: Rate follows ADR decimal form
- **WHEN** o titular cadastra um CDB prefixado com taxa "0.1250"
- **THEN** a API responde 201 e a posição guarda "0.1250"

#### Scenario: Percent-style or wrong scale rate is rejected
- **WHEN** o titular envia taxa "12.50", "0.125", "0.12500", "0.0000" ou "-0.0100"
- **THEN** a API responde 400 sem criar a posição

### Requirement: Principal and dates are validated
O principal MUST ser dinheiro BRL maior que zero, com exatamente duas casas.
A data de início MUST ser uma data ISO não posterior a hoje em
America/Sao_Paulo. A data de vencimento MUST ser posterior à data de início.
Valores inválidos MUST resultar em 400, sem criar a posição.

#### Scenario: Non-positive or over-scaled principal is rejected
- **WHEN** o titular envia principal "0.00", "-1.00" ou "1000.001"
- **THEN** a API responde 400 sem criar a posição

#### Scenario: Future start date is rejected
- **GIVEN** a data atual 2026-11-26 em America/Sao_Paulo
- **WHEN** o titular envia início 2026-11-27
- **THEN** a API responde 400 sem criar a posição

#### Scenario: Start date today is accepted
- **GIVEN** a data atual 2026-11-26 em America/Sao_Paulo
- **WHEN** o titular envia início 2026-11-26 e vencimento 2027-11-26
- **THEN** a API responde 201 e o `estimatedValue` é igual ao principal

#### Scenario: Maturity on or before start is rejected
- **WHEN** o titular envia início 2025-01-01 e vencimento 2025-01-01 ou 2024-12-31
- **THEN** a API responde 400 sem criar a posição

### Requirement: Estimated balance follows the prefixed yield formula
Nos CDBs `PREFIXED`, o `estimatedValue` MUST ser recalculado a cada leitura:
dias corridos entre início e `min(hoje, vencimento)` em America/Sao_Paulo;
fator `(1 + taxa) ^ (dias / 365)`; resultado `principal × fator` arredondado a
duas casas com HALF_EVEN só no final. Nenhuma etapa MUST usar `double`. O valor
é bruto (sem IR nem IOF). No vencimento, o estimado MUST parar de crescer.

#### Scenario: Estimate grows for a full year of accrual
- **GIVEN** a data atual 2026-11-26 em America/Sao_Paulo e um CDB com principal "10000.00", taxa "0.1250", início 2025-11-26 e vencimento 2027-11-26
- **WHEN** o titular lista as posições
- **THEN** o item traz `estimatedValue` "11250.00"

#### Scenario: Estimate freezes at maturity
- **GIVEN** a data atual 2028-01-15 em America/Sao_Paulo e um CDB com principal "10000.00", taxa "0.1000", início 2025-01-15 e vencimento 2027-01-15
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é igual ao valor no vencimento (dois anos de 365 dias) e não usa a data 2028-01-15 no expoente

#### Scenario: Estimate on start date equals principal
- **GIVEN** a data atual 2026-11-26 e um CDB com início 2026-11-26
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é igual ao principal

### Requirement: Titular lists own CDB positions
A API SHALL listar as posições do titular autenticado ordenadas pela data de
início (mais antiga primeiro) e, em empate, pelo instante de criação. Cada
item MUST trazer identificador, principal, `indexer`, `annualRate` (nulo no
CDI), `cdiPercent` (nulo no prefixado), datas, `estimatedValue` e instante de
criação. Sem posições, a resposta MUST ser uma lista vazia.

#### Scenario: Positions are listed in start-date order
- **GIVEN** o titular tem um CDB com início 2026-10-01 e outro com início 2026-09-15
- **WHEN** ele lista as posições
- **THEN** a API responde 200 com o de 2026-09-15 antes do de 2026-10-01

#### Scenario: Titular without positions gets an empty list
- **WHEN** um titular sem CDBs lista as posições
- **THEN** a API responde 200 com uma lista vazia

#### Scenario: Existing positions are listed as prefixed
- **GIVEN** um CDB cadastrado antes da existência do indexador
- **WHEN** o titular lista as posições
- **THEN** o item traz `indexer` "PREFIXED", a taxa original e `cdiPercent` nulo

### Requirement: Titular deletes a CDB position
A API SHALL permitir ao titular excluir uma das suas posições. A exclusão é
definitiva. Não existe edição de posição.

#### Scenario: Titular deletes a position
- **GIVEN** o titular tem um CDB
- **WHEN** ele exclui essa posição
- **THEN** a API responde 204 e a posição não aparece mais na listagem

#### Scenario: Deleting an unknown position
- **WHEN** o titular exclui um identificador que não existe
- **THEN** a API responde 404

### Requirement: CDB positions are visible only to their titular
Posições MUST ser acessíveis somente ao titular que as cadastrou. Não há
participantes nem compartilhamento. Outro usuário MUST receber 404, sem
revelar que a posição existe, e chamadas sem autenticação MUST receber 401.

#### Scenario: Another user does not see the titular's positions
- **GIVEN** o titular A tem um CDB
- **WHEN** o usuário B lista as posições
- **THEN** a lista de B não contém a posição de A

#### Scenario: Another user cannot delete the titular's position
- **GIVEN** o titular A tem um CDB
- **WHEN** o usuário B tenta excluir essa posição
- **THEN** a API responde 404 e a posição de A continua existindo

#### Scenario: Envelope participant gains no access
- **GIVEN** o usuário B é participante de uma verba do titular A, e A tem um CDB
- **WHEN** B lista ou tenta excluir a posição de A
- **THEN** B não vê a posição e a exclusão responde 404

#### Scenario: Unauthenticated access is refused
- **WHEN** uma chamada sem autenticação cria, lista ou exclui CDBs
- **THEN** a API responde 401

### Requirement: CDB positions follow the titular's data rights
A exportação de dados do titular MUST incluir as suas posições de CDB, com
principal, moeda, indexador, taxa ou percentual do CDI, datas de início e
vencimento e instante de criação, sem o `estimatedValue` derivado. A exclusão
da conta MUST apagar todas as posições do titular. Logs MUST NOT registrar
principal, taxa, percentual do CDI ou valores estimados.

#### Scenario: Export includes CDB positions
- **GIVEN** o titular tem um CDB prefixado e um CDB CDI
- **WHEN** ele exporta seus dados
- **THEN** a exportação traz as duas posições com principal como string decimal com duas casas, moeda "BRL", `indexer`, e taxa com quatro casas no prefixado ou `cdiPercent` com duas casas no CDI, sem campo de valor estimado

#### Scenario: Account deletion erases CDB positions
- **GIVEN** o titular tem CDBs cadastrados
- **WHEN** ele exclui a conta
- **THEN** nenhuma posição dele permanece no sistema

### Requirement: CDI percent is a positive decimal with two places
Nos CDBs `CDI`, `cdiPercent` MUST ser enviado e devolvido como string decimal
em percentual, positiva, com exatamente duas casas e no máximo "300.00"
(`110.00` equivale a 110% do CDI). A API MUST NOT aceitar escala diferente de duas casas,
zero, negativo ou valor acima do máximo.

#### Scenario: Valid CDI percent is accepted
- **WHEN** o titular cadastra um CDB CDI com `cdiPercent` "90.00", "100.00" ou "110.50"
- **THEN** a API responde 201 e a posição guarda o valor enviado

#### Scenario: Invalid CDI percent is rejected
- **WHEN** o titular envia `cdiPercent` "110", "110.000", "0.00", "-5.00", "300.01" ou "abc"
- **THEN** a API responde 400 sem criar a posição

### Requirement: CDI CDB must start inside the known CDI series
Um CDB `CDI` MUST ter data de início igual ou posterior à data de início do
primeiro período do CDI conhecido (2023-01-01 na implantação). Início anterior
MUST resultar em 400, sem criar a posição, com mensagem que cite a data mínima.

#### Scenario: Start before the series is rejected
- **WHEN** o titular cadastra um CDB CDI com início 2022-12-30
- **THEN** a API responde 400 sem criar a posição

#### Scenario: Start on the first covered day is accepted
- **GIVEN** a data atual 2026-11-26
- **WHEN** o titular cadastra um CDB CDI com início 2023-01-01
- **THEN** a API responde 201

### Requirement: CDI estimated balance follows the daily CDI series
Nos CDBs `CDI`, o `estimatedValue` MUST ser recalculado a cada leitura como
`principal × Π (1 + (cdiPercent / 100) × (CDI do dia / 100))`, com um fator
por dia útil `D` com `início ≤ D < min(hoje, vencimento)` em
America/Sao_Paulo, usando o CDI do período que cobre `D`. O resultado MUST ser
arredondado a duas casas com HALF_EVEN só no final, sem `double`, e é bruto
(sem IR nem IOF).

#### Scenario: Single period at 100 percent
- **GIVEN** a data atual 2026-11-26, o CDI "0.050788" desde 2026-09-17 e um CDB CDI com principal "10000.00", 100.00%, início 2026-09-17 e vencimento 2027-09-17
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é "10241.51" (47 dias úteis)

#### Scenario: Percent scales the daily rate
- **GIVEN** o mesmo cenário com `cdiPercent` "110.00"
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é "10265.98"

#### Scenario: Estimate crosses a CDI change
- **GIVEN** a data atual 2026-11-26, os períodos reais do BCB (mudanças em 2026-06-18, 2026-08-06 e 2026-09-17) e um CDB CDI com principal "10000.00", 100.00%, início 2026-06-01
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é "10656.97" (123 dias úteis)

#### Scenario: Change day uses the new rate
- **GIVEN** o CDI "0.053400" até 2026-06-17 e "0.052531" desde 2026-06-18, e um CDB CDI com principal "10000.00", 100.00%, início 2026-06-17, avaliado em 2026-06-19
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é "10010.60" (2026-06-17 e 2026-06-18)

### Requirement: CDI estimate stops at maturity and carries the last period forward
O `estimatedValue` de um CDB `CDI` MUST parar de crescer no vencimento. Se a
série ainda não tiver o CDI dos dias mais recentes, os dias sem período novo
MUST usar o último período conhecido, sem erro.

#### Scenario: Estimate freezes at maturity
- **GIVEN** a data atual 2026-11-26 e um CDB CDI com principal "10000.00", 100.00%, início 2026-06-01 e vencimento 2026-09-17
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é "10405.66" e não usa dias depois de 2026-09-17

#### Scenario: Estimate on start date equals principal
- **GIVEN** um CDB CDI com início hoje
- **WHEN** o titular lista as posições
- **THEN** o `estimatedValue` é igual ao principal

#### Scenario: Latest known period carries forward
- **GIVEN** o último período com início em 2026-09-17 e a atualização diária sem rodar há uma semana
- **WHEN** o titular lista as posições
- **THEN** os dias sem período novo usam o CDI do último período e a resposta é 200
