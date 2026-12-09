# Spec Delta

## ADDED Requirements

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
