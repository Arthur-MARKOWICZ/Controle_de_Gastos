## ADDED Requirements

### Requirement: Period totals
A resposta de `GET /api/v1/timeline` SHALL trazer `totals` com `income`, `expenses` e `balance`, objetos `{amount, currency}` no formato de `amount` dos itens (string decimal de duas casas, BRL), calculados sobre o período inteiro e não só sobre a página. `balance` é `income - expenses` e pode ser negativo. Eventos de sistema MUST NOT entrar nos totais.

#### Scenario: Totais do período inteiro
- **GIVEN** o titular tem, no período, a renda extra "13º salário" de "1200.00", o gasto "Mercado" de "86.40" e o gasto "Uber" de "34.50"
- **WHEN** ele consulta a timeline do período com size 1
- **THEN** `totals` traz `income` "1200.00", `expenses` "120.90" e `balance` "1079.10"

#### Scenario: Itens excluídos não somam
- **GIVEN** o titular excluiu um gasto de "50.00" e uma renda extra de "100.00" do período
- **WHEN** ele consulta a timeline
- **THEN** nenhum dos dois entra em `totals`

#### Scenario: Período vazio
- **WHEN** a pessoa consulta um período sem gastos nem rendas
- **THEN** `totals` traz os três valores "0.00"

### Requirement: Period totals follow the feed filters
Os totais MUST respeitar `from`, `to`, `types`, `q` e `author` com as mesmas regras e a mesma visibilidade do feed. Tipo ausente de `types` zera a parcela correspondente. `totals` MUST vir só quando a chamada não tem `cursor`; com `cursor` é `null`. O termo `q` MUST NOT ser registrado em logs.

#### Scenario: Totais respeitam tipo e busca
- **GIVEN** o titular tem o gasto "Farmácia" de "35.90", o gasto "Mercado" de "120.00" e a renda "Freela" de "500.00"
- **WHEN** ele consulta com types "EXPENSE" e q "farmácia"
- **THEN** `totals` traz `income` "0.00", `expenses` "35.90" e `balance` "-35.90"

#### Scenario: Eventos de sistema não somam
- **GIVEN** o titular editou e excluiu gastos no período
- **WHEN** ele consulta com types "EXPENSE_EDITED,EXPENSE_DELETED"
- **THEN** `totals` traz os três valores "0.00"

#### Scenario: Autor OTHERS
- **GIVEN** o titular tem uma renda extra e um gasto lançado pela participante
- **WHEN** ele consulta com author "OTHERS"
- **THEN** `totals.income` é "0.00" e `totals.expenses` soma só o gasto da participante

#### Scenario: Participante não soma renda do titular
- **GIVEN** a verba "Casa" está compartilhada com a participante e o titular tem a renda extra "13º salário"
- **WHEN** a participante consulta o período
- **THEN** `totals.income` é "0.00" e `totals.expenses` soma só os gastos de "Casa"

#### Scenario: Páginas seguintes não repetem totais
- **GIVEN** a primeira página devolveu `nextCursor`
- **WHEN** a pessoa consulta com esse `cursor`
- **THEN** `totals` é `null`
