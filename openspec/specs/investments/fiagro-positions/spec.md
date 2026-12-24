# investments/fiagro-positions Specification

## Purpose
Fiagros registrados como lotes da B3, apresentados à parte das ações e dos FIIs no resumo da carteira.

## Requirements

### Requirement: Fiagros appear apart from stocks and FIIs
Lotes `FIAGRO` SHALL usar a mesma cotação, preço médio, P&L e regras de acesso das ações e MUST aparecer no resumo em `fiagros`, separados de `stocks` e `fiis`. O valor é bruto: não há IR calculado sem venda.

#### Scenario: Fiagro lot in the summary
- **GIVEN** um lote "SNAG11" do tipo `FIAGRO` com custo "1000.00"
- **WHEN** o titular consulta o resumo
- **THEN** ele aparece em `fiagros` e não em `stocks` nem em `fiis`

#### Scenario: Fiagro without quote
- **GIVEN** um Fiagro sem cotação
- **WHEN** o titular consulta o resumo
- **THEN** `complete` é false e o Fiagro fica fora dos totais

#### Scenario: Third party sees nothing
- **WHEN** outro usuário consulta o resumo
- **THEN** o Fiagro do titular não aparece
