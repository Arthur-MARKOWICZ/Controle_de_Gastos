# Spec Delta

## MODIFIED Requirements

### Requirement: User registers positions from the hub
O hub SHALL permitir cadastrar ação e CDB pelos endpoints existentes e, em
sucesso, atualizar o resumo sem abrir fluxos de verba ou gasto. No CDB, o
cadastro MUST permitir escolher entre prefixado (taxa anual) e % do CDI,
mantendo o prefixado como padrão.

#### Scenario: Register stock succeeds
- **GIVEN** o usuário autenticado no hub
- **WHEN** ele cadastra uma ação válida
- **THEN** o hub reflete a posição após o resumo
- **AND** nenhum lançamento de verba é iniciado na UI

#### Scenario: Register CDB succeeds
- **GIVEN** o usuário autenticado no hub
- **WHEN** ele cadastra um CDB válido
- **THEN** o hub reflete o CDB após o resumo
- **AND** o valor estimado permanece rotulado como estimado

#### Scenario: Register CDI CDB succeeds
- **GIVEN** o usuário autenticado no hub com o indexador "% do CDI" escolhido
- **WHEN** ele informa "110" de percentual do CDI, principal e datas válidas
- **THEN** o aplicativo envia `indexer` "CDI" e `cdiPercent` "110.00", sem `annualRate`
- **AND** o hub reflete o CDB após o resumo, com o valor rotulado como estimado

#### Scenario: Invalid CDI percent blocks the request
- **GIVEN** o formulário com o indexador "% do CDI"
- **WHEN** o usuário informa percentual vazio, zero, negativo ou acima de 300
- **THEN** a tela mostra o erro e não envia o cadastro

#### Scenario: Envelope participant still manages own portfolio
- **GIVEN** um usuário que só participa de verbas de outra pessoa e tem carteira vazia
- **WHEN** ele abre Carteira e cadastra uma ação
- **THEN** o cadastro vale para a carteira dele
- **AND** a UI não oferece a carteira do dono das verbas compartilhadas

## ADDED Requirements

### Requirement: Hub labels the CDB indexer
Cada CDB listado no hub MUST indicar o indexador: "110% do CDI" para `CDI`
(com o `cdiPercent` do resumo) e "Prefixado" para os demais, mantendo o valor
estimado rotulado como estimado.

#### Scenario: CDI CDB shows its percent
- **GIVEN** o resumo com um CDB `indexer` "CDI" e `cdiPercent` "110.00"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "110% do CDI" e o valor rotulado como estimado

#### Scenario: Prefixed CDB shows its label
- **GIVEN** o resumo com um CDB `indexer` "PREFIXED"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "Prefixado"
