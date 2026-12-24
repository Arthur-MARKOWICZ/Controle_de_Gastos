## MODIFIED Requirements

### Requirement: Lot carries the asset type
O lote SHALL ter `assetType` `STOCK` (padrão), `FII` ou `FIAGRO`, informado no cadastro e devolvido na listagem e na exportação. Outro valor MUST responder 400. Lotes anteriores são `STOCK`.

#### Scenario: Old client omits the type
- **WHEN** o cadastro não envia `assetType`
- **THEN** o lote é `STOCK`

#### Scenario: Fiagro lot
- **WHEN** o titular envia `assetType` "FIAGRO"
- **THEN** o lote é gravado como `FIAGRO`

#### Scenario: Invalid type
- **WHEN** o titular envia `assetType` "ETF"
- **THEN** a API responde 400

## ADDED Requirements

### Requirement: Titular changes the asset class of a ticker
`PUT /api/v1/investments/stocks/tickers/{ticker}/asset-type` SHALL alterar o `assetType` de todos os lotes do titular autenticado com aquele ticker e responder 204. MUST NOT alterar quantidade, preço, data nem lotes de outros usuários. Tipo ausente ou inválido e ticker mal formado MUST responder 400; ticker sem lote do titular MUST responder 404; sem autenticação, 401.

#### Scenario: Two lots move together
- **GIVEN** o titular tem dois lotes de "MXRF11" como `STOCK`, a "10.00" e "11.00"
- **WHEN** ele altera a classe de "MXRF11" para `FII`
- **THEN** os dois lotes são `FII`, com os mesmos preços, quantidades e datas
- **AND** "MXRF11" aparece em `fiis` e não em `stocks`

#### Scenario: Another user's lots are untouched
- **GIVEN** os usuários A e B com lotes de "SNAG11" como `STOCK`
- **WHEN** A altera a classe para `FIAGRO`
- **THEN** os lotes de B continuam `STOCK`

#### Scenario: Third party without the ticker
- **WHEN** um usuário sem lote de "SNAG11" tenta alterar a classe
- **THEN** a API responde 404

#### Scenario: Invalid class
- **WHEN** o titular envia `assetType` "ETF"
- **THEN** a API responde 400 e nada muda
