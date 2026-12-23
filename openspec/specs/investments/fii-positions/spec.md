# investments/fii-positions Specification

## Purpose
FIIs registrados como lotes da B3, apresentados à parte das ações no resumo da carteira.

## Requirements

### Requirement: FIIs appear apart from stocks
Lotes `FII` SHALL usar a mesma cotação, preço médio, P&L e regras de acesso das ações e MUST aparecer no resumo em `fiis`, separados de `stocks`. O valor é bruto: não há IR calculado sem venda.

#### Scenario: FII lot in the summary
- **GIVEN** um lote "MXRF11" do tipo `FII`
- **WHEN** o titular consulta o resumo
- **THEN** ele aparece em `fiis` e não em `stocks`

#### Scenario: FII without quote
- **GIVEN** um FII sem cotação
- **WHEN** o titular consulta o resumo
- **THEN** `complete` é false e o FII fica fora dos totais

#### Scenario: Third party sees nothing
- **WHEN** outro usuário consulta o resumo
- **THEN** o FII do titular não aparece
