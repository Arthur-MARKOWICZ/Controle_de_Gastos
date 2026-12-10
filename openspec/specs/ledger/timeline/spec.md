# timeline Specification

## Purpose
Feed cronológico somente leitura que une gastos e rendas extras visíveis à pessoa autenticada, paginado por cursor para não duplicar nem perder itens entre páginas.

## Requirements

### Requirement: Unified timeline of expenses and incomes
A API SHALL expor `GET /api/v1/timeline` com `from` e `to` obrigatórios (datas ISO, `from` não posterior a `to`). A resposta MUST conter os gastos ativos visíveis à pessoa e as rendas extras ativas do próprio titular cuja data esteja no período, em ordem `occurredAt` desc, depois `createdAt` desc, depois `id` desc. Cada item MUST trazer `id`, `type`, `occurredAt`, `createdAt`, `amount` (string decimal com duas casas) e `description`; gastos também trazem `envelopeId` e `authorId`. Itens excluídos MUST NOT aparecer.

#### Scenario: Gastos e rendas intercalados por data
- **GIVEN** o titular tem o gasto "Mercado" de "86.40" em 2026-12-09, a renda extra "13º salário" de "1200.00" em 2026-12-08 e o gasto "Uber" de "34.50" em 2026-12-08 registrado depois dela
- **WHEN** ele consulta a linha do tempo de 2026-12-01 a 2026-12-09
- **THEN** os itens vêm na ordem "Mercado", "Uber", "13º salário"
- **AND** os valores são strings com duas casas

#### Scenario: Item excluído não aparece
- **GIVEN** o titular excluiu um gasto e uma renda extra do período
- **WHEN** ele consulta a linha do tempo
- **THEN** nenhum dos dois aparece

#### Scenario: Período inválido
- **WHEN** a pessoa consulta com `from` posterior a `to` ou com data que não é ISO
- **THEN** a API responde 400 com mensagem em português

### Requirement: Stable cursor pagination
A resposta SHALL trazer `items` e `nextCursor`; `nextCursor` é nulo quando não há mais itens. O cursor MUST ser opaco para o cliente e codificar a posição do último item `(occurredAt, createdAt, id)`. A página seguinte MUST conter só itens estritamente depois dessa posição na ordem do feed, sem duplicar nem perder item, inclusive com empate de `occurredAt` e `createdAt` e quando itens novos são registrados entre as chamadas. `size` MUST ter padrão 20 e máximo 100; valor fora de 1..100 ou cursor inválido resulta em 400. O endpoint MUST NOT aceitar `page`.

#### Scenario: Percorrer o feed sem duplicar nem perder
- **GIVEN** 5 itens no período, três deles com a mesma data e o mesmo `createdAt`
- **WHEN** a pessoa percorre o feed com size 2 seguindo `nextCursor` até ele ser nulo
- **THEN** recebe os 5 itens exatamente uma vez, na ordem do feed

#### Scenario: Item novo entre páginas não desloca a página
- **GIVEN** a pessoa leu a primeira página de size 2
- **WHEN** um gasto mais recente é registrado e ela pede a página seguinte com o cursor
- **THEN** a segunda página continua do item seguinte ao último lido, sem repetir nenhum

#### Scenario: Cursor inválido
- **WHEN** a pessoa envia cursor "abc"
- **THEN** a API responde 400

#### Scenario: Tamanho fora do limite
- **WHEN** a pessoa envia size "0" ou "101"
- **THEN** a API responde 400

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

### Requirement: Timeline authorization
O feed SHALL mostrar gastos das verbas em que a pessoa é dona ou participante, e rendas extras só do próprio titular. Participantes e terceiros MUST NOT ver rendas de outra pessoa. Sem sessão, a API MUST responder 401.

#### Scenario: Participante vê gastos da verba compartilhada, não a renda do titular
- **GIVEN** a verba "Casa" do titular está compartilhada com a participante e o titular tem a renda extra "13º salário"
- **WHEN** a participante consulta a linha do tempo do período
- **THEN** a lista contém os gastos de "Casa" e não contém "13º salário"

#### Scenario: Terceiro não vê nada alheio
- **GIVEN** gastos e rendas de outro titular sem compartilhamento com o terceiro
- **WHEN** o terceiro consulta a linha do tempo
- **THEN** a API responde 200 com `items` vazio e `nextCursor` nulo

#### Scenario: Sem sessão
- **WHEN** um cliente sem sessão consulta a linha do tempo
- **THEN** a API responde 401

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
