# investments/tesouro-positions Specification

## Purpose
Posições de Tesouro Direto sem cupom, avaliadas pelo preço de resgate publicado.

## Requirements

### Requirement: Titular registers a Treasury position
A API SHALL oferecer o catálogo de títulos sem cupom disponíveis (Prefixado, Selic e IPCA+, por vencimento) e permitir ao titular cadastrar uma posição com título, quantidade (duas casas, maior que zero), preço unitário pago (BRL) e data da compra não futura. Título fora do catálogo ou valor inválido MUST responder 400.

#### Scenario: Register a Selic position
- **GIVEN** um Tesouro Selic no catálogo
- **WHEN** o titular cadastra quantidade "2.00" a "10000.00"
- **THEN** a API responde 201 com custo "20000.00"

#### Scenario: Coupon title is not offered
- **WHEN** o titular consulta o catálogo
- **THEN** não há título com juros semestrais, RendA+ ou Educa+

### Requirement: Treasury positions are valued at the redemption price
O valor atual SHALL ser a quantidade vezes o último preço de venda publicado pelo Tesouro, arredondado a duas casas com HALF_EVEN, e MUST vir com a data desse preço. Falha na atualização MUST manter o último preço. Após o vencimento, vale o último preço publicado.

#### Scenario: Value from the latest price
- **GIVEN** quantidade "2.00", comprada a "10000.00", com preço de venda "10500.00"
- **WHEN** o titular lista as posições
- **THEN** o valor atual é "21000.00" e o rendimento bruto "1000.00"

#### Scenario: Source unavailable
- **WHEN** a atualização do preço falha
- **THEN** a listagem mantém o valor e a data anteriores

### Requirement: Treasury positions belong only to their titular
A listagem e a exclusão SHALL valer só para o titular; outro usuário MUST receber 404 e sem autenticação 401. A exportação MUST incluir as posições e a exclusão da conta MUST apagá-las. Logs MUST NOT registrar quantidades nem valores.

#### Scenario: Third party cannot delete
- **WHEN** o usuário B exclui a posição do titular A
- **THEN** a API responde 404 e a posição continua

#### Scenario: Envelope participant gains no access
- **GIVEN** B participa de uma verba de A
- **WHEN** B lista posições
- **THEN** não vê as de A
