## ADDED Requirements

### Requirement: Lot carries the asset type
O lote SHALL ter `assetType` `STOCK` (padrão) ou `FII`, informado no cadastro e devolvido na listagem e na exportação. Outro valor MUST responder 400. Lotes anteriores são `STOCK`.

#### Scenario: Old client omits the type
- **WHEN** o cadastro não envia `assetType`
- **THEN** o lote é `STOCK`

#### Scenario: Invalid type
- **WHEN** o titular envia `assetType` "ETF"
- **THEN** a API responde 400
