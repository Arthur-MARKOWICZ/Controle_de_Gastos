## ADDED Requirements

### Requirement: Hub states that quotes update at market close
A seção de ações do hub SHALL exibir um aviso em texto de que a cotação é
atualizada apenas ao final do pregão e não em tempo real. Cada posição com
cotação MUST exibir a data da cotação (`quotedAt`) junto do valor atual, em
pt-BR no fuso America/Sao_Paulo. O aviso MUST NOT depender só de cor ou ícone
para ser entendido.

#### Scenario: Notice and quote date on a quoted position
- **GIVEN** o resumo com a ação "PETR4" com `quotedAt` 2026-11-26T20:00:00Z
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a seção de ações mostra o aviso de atualização ao final do pregão
- **AND** a posição "PETR4" mostra a data 26/11/2026 junto do valor atual

#### Scenario: Unquoted position shows no date
- **GIVEN** o resumo com uma ação cujo `quotedAt` é nulo
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a posição mostra "Sem cotação" e nenhuma data
