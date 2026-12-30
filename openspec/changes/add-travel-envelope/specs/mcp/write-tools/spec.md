# Spec Delta

## ADDED Requirements

### Requirement: Writes use the envelope currency
Ao registrar ou editar gasto, o MCP SHALL usar a moeda da verba lida da API e mostrá-la na confirmação. Se o assistente informar outra moeda, a tool MUST responder erro sem escrever. O MCP MUST NOT criar viagem.

#### Scenario: Gasto em viagem em euro
- **GIVEN** a viagem "Europa" em EUR
- **WHEN** o assistente pede para registrar "40.00" nela
- **THEN** a confirmação mostra "40.00 EUR em Europa" e, aceita, o gasto é enviado em EUR

#### Scenario: Moeda divergente
- **WHEN** o assistente pede para registrar "40.00" em BRL na viagem em EUR
- **THEN** a tool responde erro sem perguntar nem escrever

#### Scenario: Criar viagem
- **WHEN** o assistente pede para criar uma verba do tipo viagem
- **THEN** a tool recusa e orienta a usar a web ou o Android
