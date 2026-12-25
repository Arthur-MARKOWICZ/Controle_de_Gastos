# app-shell Specification

## Purpose

Define como a web autenticada apresenta navegação, cabeçalho de página, tipografia e chrome compartilhado, para o usuário achar a tarefa sem decifrar o modelo interno.

## Requirements

### Requirement: Destination labels do not collide
The web app SHALL give each primary destination a label that a first-time user can distinguish from the others, without requiring knowledge of envelope purpose codes.

#### Scenario: History versus annual expenses
- **GIVEN** an authenticated owner
- **WHEN** they open the main navigation
- **THEN** the destination for ledger history is not labelled identically to annual expenses
- **AND** both destinations remain reachable

#### Scenario: Participant sees the same labels
- **GIVEN** an authenticated participant of at least one envelope
- **WHEN** they open the main navigation
- **THEN** destination labels match those shown to an owner
- **AND** a third party without a session does not see the authenticated navigation

### Requirement: Navigation fits every destination
At every supported viewport the main navigation SHALL keep primary destinations reachable without clipping labels. On viewports at most 64rem wide the budget bar SHALL show five slots: Visão geral, Verbas, Histórico, Metas and Mais, without horizontal scrolling. Destinations grouped under Mais SHALL open from that control.

#### Scenario: Medium viewport lists the five budget slots
- **GIVEN** an authenticated user and a viewport at most 64rem wide
- **WHEN** the shell renders in budget mode
- **THEN** Visão geral, Verbas, Histórico, Metas and Mais are visible
- **AND** Gastos anuais, Assinaturas, Relatórios and Configurações remain reachable from Mais

#### Scenario: Current page is indicated
- **GIVEN** an authenticated user on a primary destination
- **WHEN** the shell renders
- **THEN** the matching navigation item is marked as the current page

### Requirement: Authenticated pages share page chrome
Every authenticated page SHALL use the shared page header pattern (eyebrow, one `h1`, description, optional actions) and SHALL load the Inter typeface declared by the design tokens.

#### Scenario: Reports and history use the shared header
- **GIVEN** an authenticated user
- **WHEN** they open Relatórios or the ledger history page
- **THEN** the page uses the same header pattern as Visão geral
- **AND** primary actions use the shared button styles

#### Scenario: Settings and security use the shared header
- **GIVEN** an authenticated owner
- **WHEN** they open Configurações or Segurança
- **THEN** the page uses the shared header pattern
- **AND** the page has exactly one `h1`
- **AND** a third party cannot open those pages without authenticating

#### Scenario: Inter is the rendered UI font
- **GIVEN** any authenticated page
- **WHEN** the document loads
- **THEN** the UI font stack uses a loaded Inter face, not only an unloaded family name in CSS

### Requirement: Default destinations hide optional modules
A navegação padrão SHALL mostrar oito destinos: Visão geral, Verbas, Histórico, Metas, Gastos anuais, Assinaturas, Relatórios e Configurações. Negócio e Agentes de IA SHALL aparecer só com o módulo correspondente ativo. Enquanto as preferências carregam, o shell MUST renderizar só esses oito destinos.

#### Scenario: Boot without optional modules
- **GIVEN** preferências ainda não carregadas ou todas falsas
- **WHEN** o shell renderiza fora de `/carteira`
- **THEN** Negócio, Agentes de IA e o seletor Orçamento | Patrimônio não aparecem

### Requirement: Carteira is a primary destination
A navegação autenticada SHALL incluir o destino "Carteira" somente quando o módulo `carteira` estiver ativo ou a rota atual for `/carteira`. O destino MUST apontar para `/carteira`. Com o módulo desligado, o endereço direto MUST continuar acessível.

#### Scenario: Carteira hidden by default
- **GIVEN** um usuário autenticado com o módulo Carteira desligado
- **WHEN** ele abre a navegação principal fora de `/carteira`
- **THEN** o destino "Carteira" não aparece

#### Scenario: Direct access to Carteira
- **GIVEN** o módulo Carteira desligado
- **WHEN** o usuário abre `/carteira`
- **THEN** a página renderiza com aviso para mostrar o módulo no menu
- **AND** o seletor de área permanece visível

#### Scenario: Current page marks Carteira
- **GIVEN** um usuário autenticado em `/carteira`
- **WHEN** o shell renderiza
- **THEN** o item Carteira é marcado como página atual

### Requirement: Sidebar stays full height while scrolling
Em viewport acima de 64rem, a navegação lateral autenticada SHALL ocupar a altura total da janela e permanecer visível durante a rolagem da página, sem deixar vão vazio abaixo dela.

#### Scenario: Long overview page
- **GIVEN** um usuário autenticado em viewport acima de 64rem
- **AND** uma Visão geral mais alta que a janela
- **WHEN** ele rola até o fim da página
- **THEN** a barra lateral continua visível do topo ao rodapé da janela
- **AND** o rodapé da sidebar (tema e conta) permanece visível

#### Scenario: Page chrome does not break pinning
- **GIVEN** qualquer página autenticada em viewport acima de 64rem
- **WHEN** o documento carrega
- **THEN** `html` e `body` não criam contêiner de rolagem próprio
- **AND** não há rolagem horizontal da página
