# Spec Delta

## ADDED Requirements

### Requirement: Foreign currency period totals
Gastos de viagens em outra moeda SHALL vir em `totals.foreignExpenses`, um total por moeda, com os mesmos filtros e visibilidade dos demais totais. A lista é vazia quando não houver, e esses valores MUST NOT alterar `expenses` nem `balance`.

#### Scenario: Viagem em outra moeda
- **GIVEN** no período, o gasto "Mercado" de "86.40" em BRL e o gasto "Metrô" de "10.00" em uma viagem em GBP
- **WHEN** o titular consulta a timeline
- **THEN** os dois itens aparecem, cada um com a sua moeda
- **AND** `totals.expenses` é "86.40" e `totals.foreignExpenses` traz GBP "10.00"

#### Scenario: Terceiro
- **WHEN** quem não tem relação com a viagem consulta a timeline
- **THEN** `totals.foreignExpenses` é vazio

## MODIFIED Requirements

### Requirement: Edit and delete events show the change
O evento `EXPENSE_EDITED` SHALL trazer `entryId` do gasto, `summary` em português com o texto "antes → depois" apenas dos campos que mudaram (valor e/ou descrição; valor formatado como "R$ 86,40" ou com o símbolo da moeda da verba, campos separados por "; ") e `amount` e `description` com o estado depois da edição. O "antes" MUST vir da revisão e o "depois" MUST ser o estado seguinte do gasto (próxima revisão do mesmo gasto ou, se não houver, o estado atual). O evento `EXPENSE_DELETED` SHALL trazer `entryId`, `amount` e `description` que o gasto tinha antes de ser excluído. Valores monetários MUST ser strings decimais com duas casas. Um gasto excluído continua sem aparecer como `EXPENSE`.

#### Scenario: Edição de valor e descrição
- **GIVEN** o gasto "Mercado" de "86.40" editado para "Supermercado" de "90.00"
- **WHEN** o titular consulta a linha do tempo
- **THEN** existe um `EXPENSE_EDITED` com `entryId` do gasto e `amount` "90.00"
- **AND** o `summary` mostra o valor "86.40 → 90.00" e a descrição "Mercado → Supermercado"

#### Scenario: Só o valor mudou
- **GIVEN** o gasto "Uber" de "34.50" editado para "40.00" sem mudar a descrição
- **WHEN** o titular consulta a linha do tempo
- **THEN** o `summary` é "Valor: R$ 34,50 → R$ 40,00"

#### Scenario: Duas edições do mesmo gasto
- **GIVEN** o gasto "Mercado" de "86.40" editado para "90.00" e depois para "95.00"
- **WHEN** o titular consulta a linha do tempo
- **THEN** a edição mais antiga tem `summary` "Valor: R$ 86,40 → R$ 90,00" e a mais recente "Valor: R$ 90,00 → R$ 95,00"

#### Scenario: Exclusão
- **GIVEN** o gasto "Cinema" de "52.00" excluído
- **WHEN** o titular consulta a linha do tempo
- **THEN** existe um `EXPENSE_DELETED` com `amount` "52.00" e `description` "Cinema"
- **AND** o gasto "Cinema" não aparece como `EXPENSE`

#### Scenario: Edição em viagem de outra moeda
- **GIVEN** o gasto "Museu" de "18.00" em uma viagem em EUR editado para "20.00"
- **WHEN** o titular consulta a linha do tempo
- **THEN** o `summary` é "Valor: € 18,00 → € 20,00" e `amount` vem com currency "EUR"

### Requirement: Period totals
A resposta de `GET /api/v1/timeline` SHALL trazer `totals` com `income`, `expenses` e `balance`, objetos `{amount, currency}` no formato de `amount` dos itens (string decimal de duas casas, BRL), calculados sobre o período inteiro e não só sobre a página, e só com valores em BRL. `balance` é `income - expenses` e pode ser negativo. Eventos de sistema MUST NOT entrar nos totais.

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
