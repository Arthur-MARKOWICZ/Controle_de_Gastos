## MODIFIED Requirements

### Requirement: Timeline view scope on the page
A visão Linha do tempo SHALL reaproveitar os atalhos de período e as datas "De/Até" da página, MUST oferecer os chips de tipo e a busca por descrição, e MUST NOT mostrar verba, autor nem "Incluir excluídos", nem aplicar esses parâmetros à consulta. A visão Lista MUST manter todos os controles atuais. A visão respeita a autorização da API: participante vê gastos das verbas compartilhadas e não vê rendas do titular.

#### Scenario: Controles da lista ficam fora da timeline
- **GIVEN** a URL tem `view=timeline`, `author=ME` e `envelopeId=abc`
- **WHEN** a página renderiza
- **THEN** os seletores de verba e autor e "Incluir excluídos" não aparecem
- **AND** a consulta à timeline não envia `author`

#### Scenario: Participante não vê renda do titular
- **GIVEN** a API devolve só os gastos da verba compartilhada "Casa" para a participante
- **WHEN** ela abre a linha do tempo
- **THEN** nenhum item de renda aparece

#### Scenario: Lista inalterada
- **WHEN** a pessoa volta para "Lista"
- **THEN** busca, filtros, agrupamento, edição, exclusão e revisões funcionam como antes

## ADDED Requirements

### Requirement: Event type chips
A visão Linha do tempo SHALL mostrar, fora do painel "Filtros", um chip por tipo de evento com o rótulo do tipo ("Gasto", "Renda extra", "Recorrência confirmada", "Gasto editado", "Gasto excluído", "Mês fechado"), com multi-seleção. Chip ativo MUST ser indicado por `aria-pressed`, não só por cor. Sem chip ativo a consulta MUST NOT enviar `types` (todos os tipos). Com chips ativos, MUST enviar `types` com os tipos ativos separados por vírgula.

#### Scenario: Selecionar um tipo
- **GIVEN** a visão Linha do tempo sem chips ativos
- **WHEN** a pessoa aciona o chip "Renda extra"
- **THEN** o chip fica com `aria-pressed` verdadeiro
- **AND** a timeline é consultada com `types` "INCOME"

#### Scenario: Selecionar vários tipos
- **GIVEN** o chip "Gasto editado" ativo
- **WHEN** a pessoa aciona também "Gasto excluído"
- **THEN** a timeline é consultada com `types` "EXPENSE_EDITED,EXPENSE_DELETED"

#### Scenario: Desmarcar o último chip volta a todos
- **GIVEN** só o chip "Gasto" ativo
- **WHEN** a pessoa o aciona de novo
- **THEN** nenhum chip fica ativo
- **AND** a consulta não envia `types` e a URL não tem `types`

### Requirement: Timeline search
A visão Linha do tempo SHALL oferecer um campo de busca por descrição que atualiza o parâmetro `q` da URL após uma pausa na digitação (debounce) ou ao confirmar, e MUST enviar `q` aparado à consulta. O campo MUST aceitar no máximo 140 caracteres. `q` vazio MUST NOT ser enviado nem aparecer na URL. A busca é a mesma da Lista: o valor de `q` é mantido ao alternar de visão.

#### Scenario: Buscar com debounce
- **GIVEN** a visão Linha do tempo
- **WHEN** a pessoa digita "farmácia" e para de digitar
- **THEN** a URL passa a ter `q=farmácia` uma única vez
- **AND** a timeline é consultada com `q` "farmácia"

#### Scenario: Digitação contínua não consulta a cada tecla
- **WHEN** a pessoa digita "far" em sequência rápida
- **THEN** a timeline é consultada uma vez com `q` "far", não uma por letra

#### Scenario: Busca é compartilhada com a Lista
- **GIVEN** `q` "uber" na visão Linha do tempo
- **WHEN** a pessoa alterna para "Lista"
- **THEN** a lista filtra por "uber"

### Requirement: Today period shortcut
O grupo de atalhos de período da página SHALL incluir "Hoje", que define `from` e `to` como a data de hoje em America/Sao_Paulo. O atalho ativo MUST ser indicado por `aria-pressed` quando `from` e `to` forem iguais a hoje, e o atalho MUST estar disponível nas visões Lista e Linha do tempo.

#### Scenario: Escolher Hoje
- **GIVEN** a visão Linha do tempo com o período do mês
- **WHEN** a pessoa aciona "Hoje"
- **THEN** `from` e `to` na URL são a data de hoje
- **AND** a timeline é consultada para esse dia e "Hoje" fica com `aria-pressed` verdadeiro

### Requirement: Timeline filter state in URL
Os chips de tipo, a busca e o período da visão Linha do tempo SHALL ser lidos da URL (`types`, `q`, `from`, `to`) e escritos nela a cada mudança, criando uma entrada de histórico do navegador, de modo que abrir o link reproduza a mesma visão e o botão voltar restaure o estado anterior. Valores desconhecidos em `types` MUST ser ignorados; se nenhum valor válido restar, vale "todos". Mudar `types`, `q` ou o período MUST recomeçar o feed do primeiro item.

#### Scenario: Abrir link com filtros
- **WHEN** a pessoa abre `/gastos?view=timeline&types=INCOME,EXPENSE&q=freela`
- **THEN** os chips "Renda extra" e "Gasto" aparecem ativos e o campo de busca mostra "freela"
- **AND** a timeline é consultada com `types` "INCOME,EXPENSE" e `q` "freela"

#### Scenario: Botão voltar restaura o filtro
- **GIVEN** a pessoa ativou o chip "Gasto" e depois "Renda extra"
- **WHEN** ela usa o botão voltar do navegador
- **THEN** só "Gasto" fica ativo e a timeline é consultada com `types` "EXPENSE"

#### Scenario: Tipo desconhecido na URL
- **WHEN** a pessoa abre `/gastos?view=timeline&types=FOO,INCOME`
- **THEN** só "Renda extra" fica ativo e a consulta envia `types` "INCOME"

#### Scenario: Mudar filtro recomeça o feed
- **GIVEN** a pessoa carregou duas páginas
- **WHEN** ela ativa um chip de tipo
- **THEN** a lista mostra só a primeira página do resultado filtrado

### Requirement: Empty state with active filters
Quando a consulta devolve `items` vazio e há chip de tipo ativo ou `q` preenchido, a visão SHALL mostrar a mensagem "Nenhum evento com esses filtros" e a ação "Limpar filtros", que remove `types` e `q` da URL mantendo o período. Sem filtro ativo vale o estado vazio do período.

#### Scenario: Nada encontrado com filtro
- **GIVEN** a API responde `items` vazio para `q` "zzz"
- **WHEN** a visão renderiza
- **THEN** aparece "Nenhum evento com esses filtros" com "Limpar filtros"

#### Scenario: Limpar filtros
- **GIVEN** chips ativos e `q` "zzz" sem resultados
- **WHEN** a pessoa aciona "Limpar filtros"
- **THEN** nenhum chip fica ativo, o campo de busca fica vazio e `types` e `q` somem da URL
- **AND** `from` e `to` continuam
