# Spec Delta

## MODIFIED Requirements

### Requirement: User registers a CDB from the hub
O hub SHALL permitir cadastrar um CDB via `POST /api/v1/investments/cdbs`,
escolhendo o indexador: prefixado (principal, taxa anual, início, vencimento)
ou % do CDI (principal, percentual do CDI, início, vencimento). Em sucesso,
MUST atualizar o resumo sem criar lançamento em verba. O prefixado MUST
continuar sendo o padrão do formulário.

#### Scenario: Register CDB succeeds
- **GIVEN** o usuário autenticado no hub
- **WHEN** ele cadastra principal "10000.00", annualRate "0.1250", startDate e maturityDate válidos
- **THEN** a UI confirma o cadastro e o hub reflete o CDB após o resumo
- **AND** o valor estimado do CDB permanece rotulado como estimado

#### Scenario: Register CDI CDB succeeds
- **GIVEN** o usuário autenticado no hub com o indexador "% do CDI" escolhido
- **WHEN** ele informa "110" no campo de percentual do CDI, principal "10000.00" e datas válidas
- **THEN** a UI envia `indexer` "CDI" e `cdiPercent` "110.00", sem `annualRate`
- **AND** o hub reflete o CDB após o resumo, com o valor rotulado como estimado

#### Scenario: Invalid CDI percent blocks the request
- **GIVEN** o formulário com o indexador "% do CDI"
- **WHEN** o usuário informa percentual vazio, zero, negativo ou acima de 300
- **THEN** a UI mostra o erro e não envia o cadastro

#### Scenario: API rejects a start before the CDI series
- **GIVEN** o formulário com o indexador "% do CDI"
- **WHEN** a API responde 400 por início anterior a 2023-01-01
- **THEN** a UI mostra o erro com a data mínima sem fechar o formulário

#### Scenario: Registering does not touch envelopes
- **GIVEN** um usuário com verbas e saldos
- **WHEN** ele cadastra uma ação ou um CDB pela Carteira
- **THEN** a UI não registra gasto nem altera saldo de verba no cliente
- **AND** não navega para telas de orçamento como parte do sucesso

## ADDED Requirements

### Requirement: Hub labels the CDB indexer
Cada CDB listado no hub MUST indicar o indexador: "110% do CDI" para `CDI`
(com o `cdiPercent` do resumo) e "Prefixado" para os demais. O valor estimado
de um CDB `CDI` MUST continuar rotulado como estimado e bruto de IR e IOF.

#### Scenario: CDI CDB shows its percent
- **GIVEN** o resumo com um CDB `indexer` "CDI" e `cdiPercent` "110.00"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "110% do CDI" e o valor rotulado como estimado

#### Scenario: Prefixed CDB shows its label
- **GIVEN** o resumo com um CDB `indexer` "PREFIXED"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "Prefixado"
