# investments/price-ceiling Specification

## Purpose
Compara a cotação de cada ativo com um preço-teto calculado pelo método que o titular escolheu, sem recomendar compra ou venda.

## Requirements

### Requirement: Titular chooses method and inputs
O titular SHALL definir um método padrão (`MANUAL`, `BAZIN`, `GRAHAM` ou nenhum) e um yield de Bazin (padrão "6.00"), e, por ticker, método, preço manual, provento anual por ação, yield, LPA e VPA. O ajuste do ticker vence o padrão; o valor digitado vence o do provedor. Yield ou preço manual menor ou igual a zero MUST responder 400.

#### Scenario: Per asset override
- **GIVEN** padrão `BAZIN` e PETR4 ajustado para `MANUAL` com "40.00"
- **WHEN** o titular consulta
- **THEN** o teto de PETR4 é "40.00"

### Requirement: Ceiling calculation
O teto SHALL ser calculado assim: Manual usa o preço digitado. Bazin = provento anual por ação ÷ yield; sem valor digitado, o provento é DY 12m × preço de referência do provedor. Graham = √(22,5 × LPA × VPA), só para ações. Arredondamento HALF_EVEN apenas no resultado.

#### Scenario: Bazin with typed income
- **GIVEN** provento "2.40" e yield "6.00"
- **WHEN** calcula
- **THEN** o teto é "40.00"

#### Scenario: Graham not applicable
- **GIVEN** LPA menor ou igual a zero
- **WHEN** calcula
- **THEN** o teto é null com motivo `NOT_APPLICABLE`

#### Scenario: Missing input
- **GIVEN** método `GRAHAM` sem LPA digitado nem do provedor
- **WHEN** calcula
- **THEN** o teto é null com motivo `MISSING_DATA`

### Requirement: Margin to the quote
Com teto e cotação, o sistema SHALL informar a margem `(teto ÷ cotação − 1)` em percentual e a situação `BELOW_CEILING`, `AT_CEILING` ou `ABOVE_CEILING` da cotação. A API MUST NOT devolver texto de recomendação.

#### Scenario: Below ceiling
- **GIVEN** teto "40.00" e cotação "32.00"
- **WHEN** o titular consulta
- **THEN** margem "25.00" e situação `BELOW_CEILING`

### Requirement: Price ceiling is premium and private
Os endpoints de preço-teto MUST exigir autenticação (401) e premium (403 `PREMIUM_REQUIRED`) e agir só sobre o titular. As preferências MUST entrar na exportação e ser apagadas com a conta.

#### Scenario: Export and erasure
- **WHEN** o titular exporta os dados e depois exclui a conta
- **THEN** a exportação traz as preferências e a exclusão as apaga
