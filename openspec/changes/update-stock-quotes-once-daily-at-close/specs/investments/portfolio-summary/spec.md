## ADDED Requirements

### Requirement: Stock position exposes the quote instant
Cada item de `stocks` MUST trazer `quotedAt`, o instante de mercado da última
cotação válida do ticker em ISO 8601 UTC, ou nulo quando o ticker não tem
cotação.

#### Scenario: Quoted position shows quotedAt
- **GIVEN** a cotação de "PETR4" é "41.20" em 2026-11-26T17:00:00-03:00
- **WHEN** o titular consulta o resumo
- **THEN** o item PETR4 traz `quotedAt` 2026-11-26T20:00:00Z

#### Scenario: Unquoted position has null quotedAt
- **GIVEN** o titular tem lotes de um ticker sem cotação
- **WHEN** ele consulta o resumo
- **THEN** o item do ticker traz `quotedAt` nulo, currentValue nulo e pnl nulo

#### Scenario: Another titular's positions stay hidden
- **GIVEN** A e B têm lotes de "PETR4" e a cotação existe
- **WHEN** B consulta o resumo
- **THEN** só as posições de B aparecem, com o `quotedAt` compartilhado
