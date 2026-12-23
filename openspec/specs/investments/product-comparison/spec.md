# investments/product-comparison Specification

## Purpose
Simulação comparativa entre produtos de renda fixa, sem recomendação.

## Requirements

### Requirement: Titular compares products by simulation
`POST /api/v1/investments/comparisons` SHALL receber valor (BRL maior que zero), prazo em dias (1 a 3600) e de 1 a 6 itens (`CDB`, `LCI`, `LCA` com taxa prefixada ou % do CDI, ou `SAVINGS`) e devolver bruto, IOF, IR e líquido de cada um, na ordem do pedido, mantendo constante a última taxa conhecida. Nada é gravado. A resposta MUST NOT ordenar, destacar ou recomendar produtos. Sem autenticação 401; sem acesso premium 403 `PREMIUM_REQUIRED`; entrada inválida 400.

#### Scenario: Two products in request order
- **WHEN** o titular compara um CDB e uma LCI por 365 dias
- **THEN** recebe os dois, nessa ordem, com os líquidos pelas regras de imposto de cada um

#### Scenario: Premium denied
- **WHEN** um titular sem acesso premium compara
- **THEN** a API responde 403 `PREMIUM_REQUIRED`
