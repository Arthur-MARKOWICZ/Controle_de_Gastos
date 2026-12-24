# investments/stock-sales Specification

## Purpose
Registra as vendas de ativos da B3 do titular e deriva a posição líquida, o preço médio e o resultado realizado.

## Requirements

### Requirement: Titular records a sale
`POST /api/v1/investments/sales` SHALL registrar ticker, quantidade inteira maior que zero, preço unitário BRL maior que zero e data até hoje em America/Sao_Paulo, respondendo 201. `GET` SHALL listar e `DELETE /{id}` excluir as vendas do titular. Valores inválidos MUST responder 400. A venda MUST NOT criar lançamento em verba.

#### Scenario: Valid sale
- **GIVEN** 100 PETR4 compradas a "30.00"
- **WHEN** o titular vende 40 a "35.00"
- **THEN** a resposta é 201 com `realizedResult` "200.00" e `averagePrice` "30.00"

### Requirement: Sale cannot exceed the position
A venda MUST ser recusada quando em alguma data a quantidade vendida acumulada passar da comprada. Compras do mesmo dia contam antes das vendas. O excesso na venda MUST responder 400.

#### Scenario: Selling before buying
- **GIVEN** a única compra de PETR4 é de 2026-03-10
- **WHEN** o titular registra venda de PETR4 em 2026-03-09
- **THEN** a resposta é 400 e nada é gravado

### Requirement: Average price and realized result
O preço médio SHALL ser o custo médio ponderado das compras, recalculado em ordem cronológica; a venda não o altera. `realizedResult` = quantidade × (preço de venda − preço médio na data), arredondado com HALF_EVEN só no resultado. Vender tudo zera o custo, e uma compra posterior começa novo preço médio.

#### Scenario: Sell all and buy again
- **GIVEN** compra de 10 a "10.00", venda de 10 a "12.00" e compra de 5 a "20.00"
- **WHEN** o titular consulta a carteira
- **THEN** a posição é 5 com preço médio "20.00" e a venda mantém resultado "20.00"

#### Scenario: Loss
- **GIVEN** preço médio "30.00"
- **WHEN** vende 10 a "25.00"
- **THEN** `realizedResult` é "-50.00"

### Requirement: Sales follow the titular's data rights
Vendas MUST ser visíveis só ao titular (terceiro recebe 404, sem autenticação 401), entrar na exportação e ser apagadas com a conta. Logs MUST NOT conter ticker com quantidade ou valores.

#### Scenario: Another user deletes a sale
- **WHEN** outro usuário exclui a venda
- **THEN** a resposta é 404 e a venda permanece
