## MODIFIED Requirements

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

## ADDED Requirements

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
