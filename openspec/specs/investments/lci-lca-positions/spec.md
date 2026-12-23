# investments/lci-lca-positions Specification

## Purpose
Posições de LCI e LCA registradas pelo titular, sobre o cadastro de CDB.

## Requirements

### Requirement: Titular registers LCI and LCA positions
O cadastro de CDB SHALL aceitar `product` `CDB` (padrão), `LCI` ou `LCA`, com os mesmos indexadores, validações, listagem, exclusão, exportação e regras de acesso do CDB. Outro valor MUST responder 400. O cálculo bruto MUST ser o mesmo do CDB.

#### Scenario: Register an LCI
- **WHEN** o titular cadastra `product` "LCI", `indexer` "CDI", `cdiPercent` "95.00" e principal "10000.00"
- **THEN** a API responde 201 com `product` "LCI"

#### Scenario: Old client omits product
- **WHEN** o cadastro não envia `product`
- **THEN** a posição é "CDB"

#### Scenario: Third party cannot see it
- **WHEN** outro usuário lista as posições
- **THEN** a LCI do titular não aparece
