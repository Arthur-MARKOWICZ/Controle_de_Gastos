## ADDED Requirements

### Requirement: Carteira separates stocks, FIIs and Fiagros
A carteira no Android SHALL mostrar Ações, FIIs e Fiagros em grupos separados e rotulados, permitir cadastrar um lote como Fiagro e incluir Fiagros na evolução mensal. Grupo sem posição MUST NOT aparecer como lista vazia. O provento `FII_INCOME` MUST ser rotulado "Rendimento de FII/Fiagro".

#### Scenario: Three classes
- **GIVEN** um resumo com uma ação, um FII e um Fiagro
- **WHEN** o titular abre Carteira
- **THEN** cada ticker aparece só no seu grupo

#### Scenario: Register a Fiagro lot
- **WHEN** o titular escolhe "Fiagro" no cadastro e salva
- **THEN** a posição aparece no grupo Fiagros

#### Scenario: Only Fiagros
- **GIVEN** uma carteira só com um Fiagro
- **THEN** a tela não mostra o estado de carteira vazia

### Requirement: Titular changes the class of a position
Cada posição de ação, FII ou Fiagro SHALL oferecer, com rótulo acessível que cite o ticker, a alteração de classe. Após salvar, a posição MUST aparecer no novo grupo; em falha, a tela MUST mostrar o erro e manter a classe anterior.

#### Scenario: Move a ticker
- **GIVEN** "MXRF11" no grupo Ações
- **WHEN** o titular altera a classe para FII
- **THEN** "MXRF11" aparece no grupo FIIs com os mesmos lotes

#### Scenario: Save fails
- **WHEN** a API recusa a alteração
- **THEN** a tela mostra o erro e a posição não muda de grupo
