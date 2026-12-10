# ui-mobile/timeline Specification

## Purpose
Mostrar no app móvel o feed cronológico unificado de gastos, rendas extras e eventos de sistema, consumindo a API de linha do tempo em modo somente leitura.

## Requirements

### Requirement: Timeline view toggle in history
O `HistoryScreen` SHALL oferecer o alternador "Lista" e "Linha do tempo" com a lista como visão inicial. Alternar MUST manter o período selecionado (mês, atalhos de período) e MUST NOT alterar o comportamento da lista. Na linha do tempo, os controles exclusivos da lista (busca, verba, excluídos, edição e exclusão) MUST NOT aparecer. A opção ativa MUST ser identificável por texto e por estado de seleção, não só por cor.

#### Scenario: Abrir a linha do tempo
- **GIVEN** a pessoa está no histórico com o período "2026-12-01" a "2026-12-31"
- **WHEN** ela escolhe "Linha do tempo"
- **THEN** o app consulta o feed desse período e mostra os itens
- **AND** voltar para "Lista" mostra a lista do mesmo período

#### Scenario: Trocar de período com a linha do tempo aberta
- **GIVEN** a linha do tempo está aberta em dezembro de 2026
- **WHEN** a pessoa vai para o mês anterior
- **THEN** o feed é recarregado para novembro de 2026, começando da primeira página

### Requirement: Day grouping and totals
A linha do tempo SHALL agrupar os itens por `occurredAt`, do dia mais recente para o mais antigo, mantendo a ordem recebida da API dentro do dia. O cabeçalho do dia MUST mostrar "Hoje · dd/MM/aaaa", "Ontem · dd/MM/aaaa" ou só a data, e o total do dia com sinal: gasto e recorrência confirmada subtraem, renda extra soma; edição, exclusão e fechamento de mês não entram na soma. Um dia sem nenhum item que entre na soma MUST mostrar "—". O sinal MUST aparecer no texto, não só na cor.

#### Scenario: Total do dia com gasto e renda
- **GIVEN** no dia 2026-12-08 há o gasto "Uber" de "34.50" e a renda "13º salário" de "1200.00"
- **WHEN** a linha do tempo é exibida
- **THEN** o cabeçalho do dia mostra o total "+ R$ 1.165,50"

#### Scenario: Dia só com eventos de sistema
- **GIVEN** um dia tem apenas "Gasto editado" e "Mês fechado"
- **WHEN** a linha do tempo é exibida
- **THEN** o total do dia mostra "—"

#### Scenario: Cabeçalhos Hoje e Ontem
- **GIVEN** hoje é 2026-12-10 e há itens em 2026-12-10, 2026-12-09 e 2026-12-05
- **WHEN** a linha do tempo é exibida
- **THEN** os cabeçalhos são "Hoje · 10/12/2026", "Ontem · 09/12/2026" e "05/12/2026"

### Requirement: Item presentation by type
Cada item SHALL mostrar rótulo textual do tipo, ícone decorativo, descrição (ou o resumo, quando houver) e valor à direita quando a API o fornece. Gasto e recorrência confirmada MUST mostrar valor com "−"; renda extra, com "+"; eventos de edição, exclusão e fechamento de mês mostram o valor da API sem sinal, ou nenhum valor quando ele está ausente. O tipo MUST ser identificável pelo rótulo, não só por ícone ou cor. Valores MUST ser exibidos em BRL sem arredondar além das duas casas recebidas.

#### Scenario: Gasto e renda com sinal
- **GIVEN** o feed tem o gasto "Mercado" de "86.40" e a renda "13º salário" de "1200.00"
- **WHEN** a linha do tempo é exibida
- **THEN** "Mercado" mostra "Gasto" e "− R$ 86,40"
- **AND** "13º salário" mostra "Renda extra" e "+ R$ 1.200,00"

#### Scenario: Fechamento de mês sem valor
- **GIVEN** o feed tem um evento "MONTH_CLOSING" sem `amount`
- **WHEN** a linha do tempo é exibida
- **THEN** o item mostra o rótulo "Mês fechado" e nenhum valor

### Requirement: Cursor pagination in the client
O app SHALL carregar a primeira página do período e oferecer "Carregar mais" enquanto a API devolver `nextCursor`. Cada clique MUST pedir a página seguinte com esse cursor, anexar os itens à lista sem duplicar nenhum `id` e manter o dia já exibido como um único grupo. Ao chegar no fim (`nextCursor` nulo), o botão MUST desaparecer. Trocar de período MUST descartar cursor e itens anteriores. Um segundo clique durante uma carga em andamento MUST NOT disparar nova requisição.

#### Scenario: Carregar mais sem duplicar o dia
- **GIVEN** a primeira página termina no meio do dia 2026-12-08 e traz `nextCursor`
- **WHEN** a pessoa toca em "Carregar mais" e a segunda página traz mais itens do dia 2026-12-08 e `nextCursor` nulo
- **THEN** o dia 2026-12-08 aparece uma única vez com todos os seus itens
- **AND** o botão "Carregar mais" desaparece

#### Scenario: Falha ao carregar mais preserva o que já foi lido
- **GIVEN** a primeira página já está na tela
- **WHEN** "Carregar mais" falha
- **THEN** os itens já exibidos continuam visíveis e o app mostra mensagem em português com a opção de tentar de novo

### Requirement: Loading, empty and error states
A linha do tempo SHALL mostrar indicador de carregamento na primeira carga, estado vazio em português quando `items` vier vazio, e erro em português com ação "Tentar de novo" quando a primeira carga falhar. Sessão expirada (401) MUST seguir o mesmo fluxo de sessão expirada do restante do app.

#### Scenario: Período sem itens
- **WHEN** a API responde `items` vazio e `nextCursor` nulo
- **THEN** o app mostra "Nenhum evento neste período." e nenhum botão "Carregar mais"

#### Scenario: Falha na primeira carga
- **WHEN** a primeira requisição falha
- **THEN** o app mostra mensagem de erro em português e "Tentar de novo"
- **AND** tocar em "Tentar de novo" repete a primeira página do mesmo período

#### Scenario: Sessão expirada
- **WHEN** a API responde 401 ao carregar o feed
- **THEN** o app executa o fluxo de sessão expirada, sem mostrar erro genérico

### Requirement: Timeline visibility follows the API
O app SHALL exibir exatamente os itens que a API devolve para a pessoa autenticada e MUST NOT filtrar, reordenar nem inferir permissões no cliente. Participante vê gastos das verbas compartilhadas e não vê rendas extras do titular, conforme `ledger/timeline`; terceiro sem acesso vê o estado vazio. A linha do tempo é somente leitura: nenhum item oferece edição ou exclusão.

#### Scenario: Participante não vê renda do titular
- **GIVEN** a API devolve para a participante só gastos da verba "Casa"
- **WHEN** ela abre a linha do tempo
- **THEN** só esses gastos aparecem

#### Scenario: Terceiro sem dados
- **GIVEN** a API responde 200 com `items` vazio
- **WHEN** a pessoa abre a linha do tempo
- **THEN** o app mostra o estado vazio
