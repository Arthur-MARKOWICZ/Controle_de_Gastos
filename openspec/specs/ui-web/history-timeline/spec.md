# history-timeline Specification

## Purpose
Define a visão Linha do tempo da página de histórico web: um feed único e cronológico de gastos, rendas extras e eventos da conta, agrupado por dia.

## Requirements

### Requirement: History view switcher
A página de histórico SHALL oferecer um alternador com as opções "Lista" e "Linha do tempo", refletido no parâmetro de URL `view` (`list` ou `timeline`). Sem `view` ou com valor desconhecido, a página MUST mostrar a visão Lista, inalterada. A opção ativa MUST ser indicada de forma programática (`aria-pressed` ou equivalente) e não só por cor.

#### Scenario: Padrão é a lista
- **WHEN** a pessoa abre `/gastos` sem `view`
- **THEN** a visão Lista aparece como hoje
- **AND** "Lista" está marcada como ativa no alternador

#### Scenario: Abrir a linha do tempo pela URL
- **WHEN** a pessoa abre `/gastos?view=timeline`
- **THEN** a visão Linha do tempo aparece com "Linha do tempo" marcada como ativa

#### Scenario: Trocar de visão mantém o período
- **GIVEN** a pessoa escolheu o período de 2026-12-01 a 2026-12-09
- **WHEN** ela alterna para "Linha do tempo"
- **THEN** `from` e `to` continuam na URL e a timeline é consultada nesse período

#### Scenario: Valor desconhecido
- **WHEN** a pessoa abre `/gastos?view=foo`
- **THEN** a visão Lista aparece

### Requirement: Timeline grouped by day
A visão Linha do tempo SHALL consultar `GET /api/v1/timeline` com `from` e `to` da página e listar os itens na ordem recebida, agrupados por `occurredAt`. O cabeçalho de cada dia MUST usar "Hoje · <data>" e "Ontem · <data>" para esses dias e a data em `pt-BR` para os demais, MUST permanecer fixo (sticky) durante a rolagem e MUST mostrar o total líquido do dia. O grupo MUST ser uma lista semântica.

#### Scenario: Agrupa por dia com Hoje e Ontem
- **GIVEN** itens com `occurredAt` de hoje, de ontem e de 2026-11-30
- **WHEN** a visão renderiza
- **THEN** há três grupos, com cabeçalhos "Hoje · …", "Ontem · …" e a data de 30 de novembro
- **AND** os itens de cada dia aparecem sob o seu cabeçalho na ordem recebida da API

#### Scenario: Cabeçalho fixo
- **GIVEN** um dia com muitos itens
- **WHEN** a pessoa rola a página
- **THEN** o cabeçalho do dia visível permanece fixo no topo da lista

### Requirement: Day total
O total líquido de um dia SHALL somar os itens `INCOME` com sinal positivo e os itens `EXPENSE` e `RECURRING_CONFIRMED` com sinal negativo, em BRL formatado para `pt-BR`. Itens `EXPENSE_EDITED`, `EXPENSE_DELETED` e `MONTH_CLOSING` MUST NOT entrar na soma. Quando o dia não tem nenhum item que entre na soma, o cabeçalho MUST mostrar "—".

#### Scenario: Gastos e renda no mesmo dia
- **GIVEN** num dia o gasto "Mercado" de "86.40", o gasto "Uber" de "34.50" e a renda extra "Freela" de "200.00"
- **WHEN** a visão renderiza
- **THEN** o cabeçalho do dia mostra o total "+ R$ 79,10"

#### Scenario: Só eventos de auditoria
- **GIVEN** um dia só com `EXPENSE_EDITED` e `MONTH_CLOSING`
- **WHEN** a visão renderiza
- **THEN** o cabeçalho do dia mostra "—"

#### Scenario: Recorrência confirmada conta como saída
- **GIVEN** um dia só com `RECURRING_CONFIRMED` "Internet" de "119.90"
- **WHEN** a visão renderiza
- **THEN** o cabeçalho do dia mostra "− R$ 119,90"

### Requirement: Event type labels
Cada item SHALL mostrar ícone, rótulo textual do tipo e descrição. O tipo MUST ser identificável por texto, não só por cor ou ícone. Os rótulos são: `EXPENSE` "Gasto", `INCOME` "Renda extra", `RECURRING_CONFIRMED` "Recorrência confirmada", `EXPENSE_EDITED` "Gasto editado", `EXPENSE_DELETED` "Gasto excluído", `MONTH_CLOSING` "Mês fechado". Quando o item traz `summary`, ele MUST aparecer como texto secundário.

#### Scenario: Edição mostra o resumo
- **GIVEN** um `EXPENSE_EDITED` de "Uber" com `summary` "R$ 30,00 → R$ 34,50"
- **WHEN** a visão renderiza
- **THEN** o item mostra o rótulo "Gasto editado", a descrição "Uber" e o texto "R$ 30,00 → R$ 34,50"

### Requirement: Event amounts
O valor SHALL aparecer alinhado à direita em BRL `pt-BR` quando o item tem `amount`. Entradas e saídas MUST ser distinguíveis por sinal ("+" e "−"), além de cor. `MONTH_CLOSING` não tem valor e MUST NOT exibir "R$".

#### Scenario: Gasto e renda
- **GIVEN** o gasto "Mercado" de "86.40" e a renda extra "13º salário" de "1200.00"
- **WHEN** a visão renderiza
- **THEN** "Mercado" aparece com o rótulo "Gasto" e valor "− R$ 86,40"
- **AND** "13º salário" aparece com o rótulo "Renda extra" e valor "+ R$ 1.200,00"

#### Scenario: Fechamento sem valor
- **GIVEN** um `MONTH_CLOSING` sem `amount`
- **WHEN** a visão renderiza
- **THEN** o item mostra o rótulo "Mês fechado" e nenhum valor em reais

### Requirement: Load more by cursor
A visão SHALL carregar a primeira página da timeline com `size` padrão e MUST oferecer "Carregar mais" enquanto `nextCursor` não for nulo. Acionar o controle MUST buscar a página seguinte com o cursor recebido e acrescentar os itens ao fim da lista sem repetir nem remover os já exibidos. Sem `nextCursor`, o controle MUST NOT aparecer. Mudar o período ou alternar de visão MUST recomeçar do primeiro item.

#### Scenario: Carregar a próxima página
- **GIVEN** a primeira página trouxe 20 itens e `nextCursor` "abc"
- **WHEN** a pessoa aciona "Carregar mais"
- **THEN** a API é chamada com `cursor` "abc"
- **AND** os itens novos aparecem depois dos anteriores
- **AND** os cabeçalhos de dia continuam sem duplicar o dia que atravessa as páginas

#### Scenario: Fim do feed
- **GIVEN** a resposta traz `nextCursor` nulo
- **WHEN** a visão renderiza
- **THEN** "Carregar mais" não aparece

#### Scenario: Mudar o período recomeça
- **GIVEN** a pessoa carregou duas páginas
- **WHEN** ela escolhe "Mês passado"
- **THEN** a lista mostra só a primeira página do novo período

### Requirement: Timeline states
A visão SHALL mostrar um indicador de carregamento (`role="status"`) na primeira carga, um estado vazio quando o período não tem itens e uma mensagem de erro com "Tentar novamente" quando a consulta falha. O estado vazio sem filtros ativos MUST oferecer a ação "Registrar gasto" quando a pessoa pode registrar gastos, e MUST NOT oferecê-la quando não pode. Falha ao carregar mais MUST manter os itens já exibidos e oferecer nova tentativa. Sessão ausente MUST seguir o comportamento já usado pela página para 401.

#### Scenario: Carregando
- **WHEN** a primeira consulta está em andamento
- **THEN** a visão mostra um indicador de carregamento com `role="status"`

#### Scenario: Período vazio
- **GIVEN** a API responde `items` vazio e `nextCursor` nulo
- **WHEN** a visão renderiza
- **THEN** o estado vazio diz que não há eventos no período

#### Scenario: Vazio com ação de registrar
- **GIVEN** a API responde `items` vazio, não há filtros ativos e a pessoa pode registrar gastos
- **WHEN** a visão renderiza
- **THEN** o estado vazio mostra o botão "Registrar gasto"
- **AND** acioná-lo abre o mesmo registro de gasto da página

#### Scenario: Vazio sem permissão de registrar
- **GIVEN** a API responde `items` vazio, não há filtros ativos e a pessoa não pode registrar gastos
- **WHEN** a visão renderiza
- **THEN** o botão "Registrar gasto" não aparece

#### Scenario: Erro na primeira carga
- **GIVEN** a API responde 500
- **WHEN** a visão renderiza
- **THEN** uma mensagem de erro aparece com "Tentar novamente"
- **AND** acionar o controle repete a consulta

#### Scenario: Erro ao carregar mais
- **GIVEN** a pessoa já vê uma página de itens
- **WHEN** a busca da página seguinte falha
- **THEN** os itens exibidos continuam na tela
- **AND** uma mensagem de erro com "Tentar novamente" aparece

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

### Requirement: Timeline live announcements
A visão SHALL manter uma região `aria-live="polite"` presente durante toda a vida da visão, inclusive enquanto o feed recarrega, e MUST anunciar nela o resultado ao fim de cada carregamento: o total de eventos exibidos (singular e plural corretos) ou que não há eventos. Após "Carregar mais" concluir, MUST anunciar quantos eventos entraram. A região MUST NOT anunciar durante o carregamento e MUST NOT mover o foco.

#### Scenario: Trocar filtro anuncia o resultado
- **GIVEN** a pessoa vê a timeline com 3 eventos
- **WHEN** ela ativa o chip "Gasto" e a consulta devolve 2 eventos
- **THEN** a região `aria-live` passa a dizer "2 eventos"
- **AND** a região é a mesma de antes da troca

#### Scenario: Um evento no singular
- **WHEN** a consulta devolve 1 evento
- **THEN** a região diz "1 evento"

#### Scenario: Nenhum resultado anunciado
- **WHEN** a consulta devolve `items` vazio
- **THEN** a região diz que nenhum evento foi encontrado

#### Scenario: Carregar mais anuncia a quantidade
- **GIVEN** a primeira página trouxe 20 eventos
- **WHEN** a pessoa aciona "Carregar mais" e chegam 5 eventos
- **THEN** a região diz que 5 eventos foram carregados
- **AND** o foco não sai do lugar em que estava

### Requirement: Timeline keyboard and focus
Todos os controles da visão ("Carregar mais", "Tentar novamente", "Limpar filtros", "Registrar gasto", chips e busca) SHALL ser elementos nativos alcançáveis por Tab e acionáveis por Enter ou Espaço, com nome acessível e foco visível. Quando "Carregar mais" desaparece porque o feed acabou e ele tinha o foco, o foco MUST ir para o título da visão, nunca para o `body`. A lista de eventos MUST ser uma lista semântica, com um cabeçalho de nível 3 por dia.

#### Scenario: Controles acessíveis por nome
- **WHEN** a visão renderiza com mais páginas, e depois em erro e em vazio com filtro
- **THEN** "Carregar mais", "Tentar novamente" e "Limpar filtros" são encontrados como `button` pelo nome acessível

#### Scenario: Foco ao esgotar o feed
- **GIVEN** "Carregar mais" tem o foco e a próxima página traz `nextCursor` nulo
- **WHEN** o carregamento termina
- **THEN** o foco está no título "Linha do tempo"

#### Scenario: Foco permanece com mais páginas
- **GIVEN** "Carregar mais" tem o foco e a próxima página traz `nextCursor` não nulo
- **WHEN** o carregamento termina
- **THEN** o foco continua em "Carregar mais"

#### Scenario: Lista semântica
- **WHEN** a visão renderiza eventos de dois dias
- **THEN** há uma lista (`list`) por dia com um item (`listitem`) por evento
- **AND** cada dia tem um cabeçalho de nível 3

### Requirement: Period summary strip
A visão Linha do tempo SHALL mostrar no topo uma faixa com "Entradas", "Saídas" e "Saldo" do período filtrado, usando `totals` da primeira página, formatados em BRL. O saldo negativo MUST aparecer com sinal "−", não só por cor. Com o feed vazio a faixa mostra "R$ 0,00" nos três.

#### Scenario: Faixa com totais do período
- **GIVEN** a API devolve `totals` com `income` "5200.00", `expenses` "1842.30" e `balance` "3357.70"
- **WHEN** a pessoa abre a linha do tempo
- **THEN** a faixa mostra "Entradas R$ 5.200,00", "Saídas R$ 1.842,30" e "Saldo R$ 3.357,70"

#### Scenario: Saldo negativo
- **GIVEN** `balance` "-120.00"
- **WHEN** a faixa renderiza
- **THEN** o saldo aparece como "−R$ 120,00"

#### Scenario: Filtro atualiza a faixa
- **GIVEN** a faixa mostra os totais do mês
- **WHEN** a pessoa ativa o chip "Renda extra"
- **THEN** a timeline é consultada com `types` "INCOME" e a faixa mostra os novos totais

#### Scenario: Carregar mais não muda a faixa
- **GIVEN** a faixa mostra "Saídas R$ 1.842,30" e há `nextCursor`
- **WHEN** a pessoa aciona "Carregar mais" e a API devolve `totals` `null`
- **THEN** a faixa continua com "Saídas R$ 1.842,30"

#### Scenario: Erro não mostra valores
- **WHEN** a primeira consulta falha
- **THEN** o aviso de erro aparece e a faixa não mostra valores

### Requirement: Period summary follows filters and states
A faixa MUST refletir `from`, `to`, `types` e `q` da página, ser atualizada quando um filtro muda e MUST NOT mudar ao carregar mais páginas. Em carregamento mostra um esqueleto e em erro MUST NOT mostrar valores. A mudança dos totais MUST ser anunciada em região `aria-live="polite"`.

#### Scenario: Anúncio da mudança
- **GIVEN** a faixa mostra os totais do mês
- **WHEN** a pessoa ativa um chip e os totais mudam
- **THEN** a região `aria-live` anuncia os novos totais

### Requirement: Expandable timeline items
Itens `EXPENSE`, `RECURRING_CONFIRMED` e `EXPENSE_EDITED` SHALL ser expansíveis por um botão de disclosure com nome acessível, `aria-expanded` e `aria-controls` apontando para o painel de detalhes. Itens `INCOME`, `MONTH_CLOSING` e `EXPENSE_DELETED` MUST permanecer sem controle de expansão. O painel MUST mostrar a verba (quando conhecida), a data, o valor e a descrição do item. Expandir ou recolher MUST NOT mover o foco nem recarregar o feed, e vários itens MAY ficar expandidos ao mesmo tempo.

#### Scenario: Expandir um gasto
- **GIVEN** o feed mostra o gasto "Mercado" de "86.40" da verba "Alimentação"
- **WHEN** a pessoa aciona o botão do item
- **THEN** o botão passa a `aria-expanded="true"` e o painel mostra "Alimentação", a data, "R$ 86,40" e "Mercado"
- **AND** acioná-lo de novo recolhe o painel

#### Scenario: Itens sem expansão
- **GIVEN** o feed mostra uma renda extra, um fechamento de mês e um gasto excluído
- **WHEN** a visão renderiza
- **THEN** nenhum deles tem botão de expansão

### Requirement: Expense actions in the timeline
O painel de `EXPENSE` e `RECURRING_CONFIRMED` SHALL oferecer "Editar", "Excluir" e "Alterações". "Editar" MUST abrir o diálogo de edição da página, preenchido com verba, valor e descrição do item. "Excluir" MUST abrir a confirmação da lista e oferecer "Desfazer" como ela. "Alterações" MUST abrir o diálogo de revisões do gasto.

#### Scenario: Dono edita pelo feed
- **GIVEN** o feed mostra o gasto "Mercado" de "86.40" de uma verba da qual a pessoa é dona
- **WHEN** ela expande o item e aciona "Editar"
- **THEN** o diálogo "Editar gasto" abre com a verba, "86,40" e "Mercado" preenchidos
- **AND** ao salvar, o gasto é atualizado pela mesma chamada usada na lista

#### Scenario: Excluir com desfazer
- **GIVEN** o painel de um gasto do dono está aberto
- **WHEN** ela aciona "Excluir" e confirma
- **THEN** o gasto é excluído pela mesma chamada da lista
- **AND** a notificação oferece "Desfazer", que recria o gasto

#### Scenario: Ver alterações do gasto
- **GIVEN** o painel de um gasto do dono está aberto
- **WHEN** ela aciona "Alterações"
- **THEN** o diálogo de revisões lista as alterações desse gasto

### Requirement: Expense actions only for owners
As ações "Editar", "Excluir" e "Alterações" do painel SHALL aparecer somente quando a pessoa é dona da verba do gasto; participante MUST ver só os detalhes e o link para a verba. Se a verba do item não estiver na lista da página, as ações MUST NOT aparecer.

#### Scenario: Participante não vê ações de gasto
- **GIVEN** a pessoa é participante da verba do gasto exibido
- **WHEN** ela expande o item
- **THEN** o painel mostra os detalhes e "Abrir verba"
- **AND** "Editar", "Excluir" e "Alterações" não aparecem

#### Scenario: Verba desconhecida
- **GIVEN** a verba do gasto não está na lista de verbas da página
- **WHEN** a pessoa expande o item
- **THEN** o painel não mostra ações de gasto

### Requirement: Revisions from the edited event
O painel de `EXPENSE_EDITED` SHALL oferecer "Alterações" do gasto de origem, identificado por `entryId`. O diálogo MUST carregar as revisões desse `entryId`.

#### Scenario: Alterações a partir do evento de edição
- **GIVEN** o feed mostra um evento `EXPENSE_EDITED` com `entryId`
- **WHEN** ela expande o item e aciona "Alterações"
- **THEN** o diálogo de revisões carrega as revisões desse `entryId`

### Requirement: Open envelope link
O painel de `EXPENSE` e `RECURRING_CONFIRMED` SHALL conter o link "Abrir verba" para `/verbas?month=AAAA-MM`, com o mês de `occurredAt` do item. O link MUST ser um link de navegação (não botão) e MUST aparecer para dono e participante.

#### Scenario: Link com o mês do gasto
- **GIVEN** o gasto "Mercado" de 2026-11-20
- **WHEN** a pessoa expande o item
- **THEN** "Abrir verba" aponta para `/verbas?month=2026-11`

### Requirement: Feed refresh after actions
Depois de editar ou excluir um gasto pelo feed, a visão SHALL recarregar a primeira página e o resumo do período com os filtros atuais, de modo que o evento novo (`EXPENSE_EDITED` ou `EXPENSE_DELETED`) apareça no topo e os totais reflitam a mudança. O resultado MUST ser anunciado pela região `aria-live` existente. Cancelar um diálogo MUST NOT recarregar o feed.

#### Scenario: Edição aparece no topo
- **GIVEN** a pessoa edita o valor de "Mercado" de "86.40" para "90.00" pelo feed
- **WHEN** o salvamento termina
- **THEN** o feed recarrega e o evento "Gasto editado" aparece entre os primeiros do dia
- **AND** o resumo do período reflete "90.00"

#### Scenario: Exclusão aparece no topo
- **GIVEN** a pessoa exclui "Cinema" pelo feed
- **WHEN** a exclusão termina
- **THEN** "Cinema" some como gasto e o evento "Gasto excluído" aparece no topo

#### Scenario: Cancelar não recarrega
- **GIVEN** o diálogo de edição aberto pelo feed
- **WHEN** a pessoa cancela
- **THEN** o feed não é recarregado

### Requirement: Expanded item keyboard and focus
O botão de disclosure MUST ser operável por Enter e Espaço e ter foco visível. Ao fechar um diálogo aberto a partir do painel (por cancelar, salvar ou fechar), o foco SHALL voltar ao botão de disclosure do item, se ele ainda existir. Ações com falha MUST mostrar a mensagem de erro já usada pela página.

#### Scenario: Foco volta ao item
- **GIVEN** a pessoa abriu "Editar" a partir do painel de um gasto
- **WHEN** ela cancela o diálogo
- **THEN** o foco volta ao botão de disclosure desse item

#### Scenario: Teclado
- **GIVEN** o foco no botão de disclosure
- **WHEN** a pessoa pressiona Enter ou Espaço
- **THEN** o painel expande ou recolhe
