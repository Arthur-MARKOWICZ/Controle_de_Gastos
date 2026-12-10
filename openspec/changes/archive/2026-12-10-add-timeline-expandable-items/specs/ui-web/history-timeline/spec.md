## ADDED Requirements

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
