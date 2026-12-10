# Spec Delta

## Purpose
Estende o feed da linha do tempo com eventos de sistema e auditoria: fechamento de mês, recorrência confirmada, edição e exclusão de gasto.

## MODIFIED Requirements

### Requirement: Timeline filters
A API SHALL aceitar `types` (lista separada por vírgula de `EXPENSE`, `INCOME`, `MONTH_CLOSING`, `RECURRING_CONFIRMED`, `EXPENSE_EDITED` e `EXPENSE_DELETED`; ausente ou vazio equivale a todos), `q` (descrição contém o termo, sem diferenciar caixa, com `%` e `_` literais, espaços nas pontas ignorados, máximo 140 caracteres) e `author` (`ME` ou `OTHERS`). Valor desconhecido em `types` ou `author`, ou `q` longo demais, MUST resultar em 400. Rendas extras têm como autor o próprio titular: entram com `ME` e saem com `OTHERS`. O termo `q` MUST NOT ser registrado em logs.

#### Scenario: Só rendas
- **GIVEN** o titular tem gastos e rendas extras no período
- **WHEN** ele consulta com types "INCOME"
- **THEN** a lista contém só rendas

#### Scenario: Busca textual
- **GIVEN** o titular tem o gasto "Farmácia São João" e a renda "Freela"
- **WHEN** ele consulta com q "farmácia"
- **THEN** a lista contém só o gasto "Farmácia São João"

#### Scenario: Filtro de autor
- **GIVEN** a verba "Casa" do titular tem um gasto lançado por ele e outro pela participante, e o titular tem uma renda extra
- **WHEN** o titular consulta com author "OTHERS"
- **THEN** a lista contém só o gasto lançado pela participante
- **AND** com author "ME" contém o gasto dele e a renda extra

#### Scenario: Tipo desconhecido
- **WHEN** a pessoa consulta com types "FOO"
- **THEN** a API responde 400

## ADDED Requirements

### Requirement: System and audit event types
O feed SHALL incluir, além de `EXPENSE` e `INCOME`, os tipos `MONTH_CLOSING` (fechamento do mês marcado como visto), `RECURRING_CONFIRMED` (ocorrência de recorrência confirmada), `EXPENSE_EDITED` (edição de gasto) e `EXPENSE_DELETED` (exclusão lógica de gasto). O parâmetro `types` MUST aceitar todos os seis valores, isolados ou combinados; ausente ou vazio equivale a todos. Cada evento MUST respeitar `from`, `to`, `q` e `author` com as regras do feed, a ordem `occurredAt` desc, `createdAt` desc, `id` desc e o cursor. O `id` do evento MUST ser estável entre chamadas.

#### Scenario: Cada tipo aparece e filtra isoladamente
- **GIVEN** o titular fechou o mês "2026-11", confirmou a recorrência "Internet", editou o gasto "Mercado" e excluiu o gasto "Cinema" em 2026-12-09
- **WHEN** ele consulta a linha do tempo de 2026-12-01 a 2026-12-09 com types "MONTH_CLOSING", depois "RECURRING_CONFIRMED", "EXPENSE_EDITED" e "EXPENSE_DELETED", um por vez
- **THEN** cada consulta devolve exatamente o evento daquele tipo

#### Scenario: Tipos combinados
- **GIVEN** o titular tem gastos e eventos de edição e exclusão no período
- **WHEN** ele consulta com types "EXPENSE_EDITED,EXPENSE_DELETED"
- **THEN** a lista contém só eventos desses dois tipos

#### Scenario: Sem filtro devolve todos os tipos
- **GIVEN** o titular tem um evento de cada um dos seis tipos no período
- **WHEN** ele consulta sem `types`
- **THEN** a lista contém os seis eventos, em ordem do mais recente para o mais antigo

#### Scenario: Paginação percorre eventos de sistema sem duplicar
- **GIVEN** 5 eventos de tipos variados, dois deles com o mesmo `occurredAt` e `createdAt`
- **WHEN** a pessoa percorre o feed com size 2 seguindo `nextCursor`
- **THEN** recebe os 5 eventos exatamente uma vez

### Requirement: System event timing
Eventos de sistema SHALL entrar no feed no momento em que ocorreram, não na data do fato original. `createdAt` MUST ser o instante do evento (marcação do fechamento, confirmação da ocorrência, edição ou exclusão) e `occurredAt` MUST ser a data desse instante em America/Sao_Paulo. O filtro `from`/`to` MUST se aplicar a essa data.

#### Scenario: Edição de gasto antigo entra no dia da edição
- **GIVEN** um gasto de 2026-11-20 editado em 2026-12-09 às 21:15 em America/Sao_Paulo
- **WHEN** o titular consulta de 2026-12-09 a 2026-12-09
- **THEN** o evento `EXPENSE_EDITED` aparece com `occurredAt` "2026-12-09"
- **AND** consultando só 2026-11-20 o evento não aparece

#### Scenario: Instante perto da meia-noite
- **GIVEN** uma exclusão em 2026-12-10T02:30:00Z (2026-12-09 23:30 em America/Sao_Paulo)
- **WHEN** o titular consulta de 2026-12-09 a 2026-12-09
- **THEN** o evento `EXPENSE_DELETED` aparece com `occurredAt` "2026-12-09"

### Requirement: Edit and delete events show the change
O evento `EXPENSE_EDITED` SHALL trazer `entryId` do gasto, `summary` em português com o texto "antes → depois" apenas dos campos que mudaram (valor e/ou descrição; valor formatado como "R$ 86,40", campos separados por "; ") e `amount` e `description` com o estado depois da edição. O "antes" MUST vir da revisão e o "depois" MUST ser o estado seguinte do gasto (próxima revisão do mesmo gasto ou, se não houver, o estado atual). O evento `EXPENSE_DELETED` SHALL trazer `entryId`, `amount` e `description` que o gasto tinha antes de ser excluído. Valores monetários MUST ser strings decimais com duas casas. Um gasto excluído continua sem aparecer como `EXPENSE`.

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

### Requirement: Month closing and recurring confirmation events
O evento `MONTH_CLOSING` SHALL ser gerado por cada fechamento marcado como visto pelo titular, com o mês fechado em `description` (ex.: "2026-11"), sem `amount`. O evento `RECURRING_CONFIRMED` SHALL ser gerado por cada ocorrência confirmada, com `amount` igual ao valor do gasto gerado (que pode diferir do sugerido), `description` da recorrência (ou da verba, se vazia) e `entryId` do gasto. Ocorrências pendentes ou descartadas MUST NOT gerar evento.

#### Scenario: Fechamento marcado como visto
- **GIVEN** o titular marcou como visto o fechamento de "2026-11" em 2026-12-03
- **WHEN** ele consulta a linha do tempo desse dia
- **THEN** existe um `MONTH_CLOSING` com `description` "2026-11" e sem `amount`

#### Scenario: Recorrência confirmada com valor ajustado
- **GIVEN** a ocorrência de "Internet" sugerida em "119.90" confirmada com "125.00"
- **WHEN** o titular consulta a linha do tempo
- **THEN** existe um `RECURRING_CONFIRMED` com `description` "Internet" e `amount` "125.00"

#### Scenario: Pendente e descartada não geram evento
- **GIVEN** uma ocorrência pendente e outra descartada no período
- **WHEN** o titular consulta a linha do tempo
- **THEN** nenhuma delas aparece

### Requirement: System event authorization
Eventos de sistema SHALL ser visíveis somente ao titular: `MONTH_CLOSING` e `RECURRING_CONFIRMED` só ao dono do fechamento e da recorrência, `EXPENSE_EDITED` e `EXPENSE_DELETED` só ao dono da verba do gasto (mesma regra da consulta de revisões). Participantes e terceiros MUST NOT ver esses eventos, e o gasto comum da verba compartilhada continua visível ao participante como `EXPENSE`. O filtro `author` MUST tratar eventos de sistema como do titular: entram com `ME` e saem com `OTHERS`. `q` MUST filtrar pela `description` do evento. Sem sessão, a API MUST responder 401.

#### Scenario: Participante não vê eventos de sistema do titular
- **GIVEN** a verba "Casa" compartilhada com a participante, e o titular editou e excluiu gastos dela e confirmou uma recorrência
- **WHEN** a participante consulta a linha do tempo do período
- **THEN** a lista contém os gastos de "Casa" como `EXPENSE` e nenhum evento de edição, exclusão, recorrência ou fechamento

#### Scenario: Terceiro não vê nada
- **GIVEN** eventos de sistema de outro titular
- **WHEN** um terceiro consulta a linha do tempo
- **THEN** a API responde 200 com `items` vazio e `nextCursor` nulo

#### Scenario: Filtro de autor
- **GIVEN** o titular tem eventos de sistema e a participante lançou um gasto em "Casa"
- **WHEN** o titular consulta com author "OTHERS"
- **THEN** a lista contém só o gasto da participante, sem eventos de sistema

#### Scenario: Busca textual
- **GIVEN** os eventos "Internet" (recorrência) e "Mercado" (edição)
- **WHEN** o titular consulta com q "internet"
- **THEN** a lista contém só o evento `RECURRING_CONFIRMED` "Internet"
