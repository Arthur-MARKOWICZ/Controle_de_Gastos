# Spec Delta

## MODIFIED Requirements

### Requirement: Soma dos gastos filtrados
A página do histórico SHALL incluir `matchedTotal` (Money BRL, string decimal com duas casas). Ele é a soma dos gastos **ativos** que atendem a todos os filtros no período, considerando todas as páginas e não só a atual, e só verbas em `BRL`. Gastos de viagens em outra moeda SHALL vir em `foreignTotals`, um total por moeda com os mesmos filtros, vazio quando não houver. Gastos excluídos MUST NOT entrar na soma, mesmo com `includeDeleted` true.

#### Scenario: Quanto gastei na farmácia
- **GIVEN** o titular tem no período os gastos "Farmácia X" de "35.90" e "Farmácia X" de "12.10", e "Mercado" de "200.00"
- **WHEN** ele consulta o histórico com q "farmácia x" e size 1
- **THEN** matchedTotal é "48.00" com currency "BRL"
- **AND** hasNext é true

#### Scenario: Excluído não soma
- **GIVEN** o titular tem "Farmácia X" ativo de "35.90" e "Farmácia X" excluído de "50.00"
- **WHEN** ele consulta com q "farmácia" e includeDeleted true
- **THEN** a lista mostra os dois gastos
- **AND** matchedTotal é "35.90"

#### Scenario: Nenhum resultado
- **WHEN** o titular consulta com um termo que não casa com nada
- **THEN** a lista é vazia e matchedTotal é "0.00"

#### Scenario: Moeda estrangeira tem subtotal próprio
- **GIVEN** no período, "Jantar" de "100.00" em uma verba em BRL e "Jantar" de "40.00" em uma viagem em EUR
- **WHEN** o titular consulta com q "jantar"
- **THEN** a lista mostra os dois gastos, cada um com a sua moeda
- **AND** matchedTotal é "100.00" e foreignTotals traz EUR "40.00"

#### Scenario: Filtro por viagem em outra moeda
- **GIVEN** uma viagem em EUR com gastos de "300.00"
- **WHEN** a pessoa filtra o histórico por essa verba
- **THEN** matchedTotal é "0.00" e foreignTotals traz EUR "300.00"
