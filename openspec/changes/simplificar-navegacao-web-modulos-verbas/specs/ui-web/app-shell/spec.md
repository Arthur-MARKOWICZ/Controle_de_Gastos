# ui-web/app-shell Delta

## MODIFIED Requirements

### Requirement: Navigation fits every destination
At every supported viewport the main navigation SHALL keep primary destinations reachable without clipping labels. On viewports at most 64rem wide the budget bar SHALL show five slots: Visão geral, Verbas, Histórico, Metas and Mais. Destinations grouped under Mais SHALL open from that control without horizontal scrolling of the bar.

#### Scenario: Medium viewport lists all destinations
- **GIVEN** an authenticated user and a viewport at most 64rem wide
- **WHEN** the shell renders in budget mode
- **THEN** the five slots Visão geral, Verbas, Histórico, Metas and Mais are visible
- **AND** Gastos anuais, Assinaturas, Relatórios and Configurações remain reachable from Mais

#### Scenario: Current page is indicated
- **GIVEN** an authenticated user on a primary destination
- **WHEN** the shell renders
- **THEN** the matching navigation item is marked as the current page

### Requirement: Carteira is a primary destination
A navegação autenticada SHALL incluir o destino "Carteira" somente quando o módulo `carteira` estiver ativo ou a rota atual for `/carteira`. O destino MUST apontar para `/carteira`. Com o módulo desligado, o endereço direto MUST continuar acessível.

#### Scenario: Carteira hidden by default
- **GIVEN** um usuário autenticado com o módulo Carteira desligado
- **WHEN** ele abre a navegação principal fora de `/carteira`
- **THEN** o destino "Carteira" e o seletor Orçamento | Patrimônio não aparecem

#### Scenario: Direct access to Carteira
- **GIVEN** o módulo Carteira desligado
- **WHEN** o usuário abre `/carteira`
- **THEN** a página renderiza com aviso para mostrar o módulo no menu
- **AND** o seletor de área permanece visível

#### Scenario: Current page marks Carteira
- **GIVEN** um usuário autenticado em `/carteira`
- **WHEN** o shell renderiza
- **THEN** o item Carteira é marcado como página atual

## ADDED Requirements

### Requirement: Default destinations hide optional modules
A navegação padrão SHALL mostrar oito destinos: Visão geral, Verbas, Histórico, Metas, Gastos anuais, Assinaturas, Relatórios e Configurações. Negócio e Agentes de IA SHALL aparecer só com o módulo correspondente ativo. Enquanto as preferências carregam, o shell MUST renderizar só esses oito destinos.

#### Scenario: Boot without optional modules
- **GIVEN** preferências ainda não carregadas ou todas falsas
- **WHEN** o shell renderiza
- **THEN** Negócio, Agentes de IA e o seletor de área não aparecem
