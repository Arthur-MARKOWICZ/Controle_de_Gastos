## MODIFIED Requirements

### Requirement: Lines follow the manual registration rules
Cada linha MUST seguir as regras de ticker, quantidade, preço (até duas casas, maior que zero) e
data (até hoje em America/Sao_Paulo) do cadastro manual. `tipo` vazio MUST ser ação; só `acao`,
`ação`, `fii` e `fiagro` são aceitos, sem diferenciar maiúsculas.

#### Scenario: Excel cell types
- **WHEN** a data vem como célula de data ou texto `YYYY-MM-DD` e o preço como número ou texto com ponto ou vírgula decimal
- **THEN** a linha é aceita com o mesmo valor

#### Scenario: Price with three decimals
- **WHEN** o preço é 38.475
- **THEN** a linha é `REJECTED`, sem arredondar

#### Scenario: FII and unknown type
- **WHEN** uma linha tem `tipo` "FII" e outra "etf"
- **THEN** a primeira é um lote de FII e a segunda é `REJECTED`

#### Scenario: Fiagro type
- **WHEN** uma linha tem `tipo` "Fiagro"
- **THEN** a linha é um lote de Fiagro
