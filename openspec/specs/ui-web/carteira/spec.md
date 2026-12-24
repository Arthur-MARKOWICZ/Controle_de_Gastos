# carteira Specification

## Purpose

Oferece na web autenticada a área Carteira: ver totais e P&L, cadastrar ações
e CDBs e excluir posições, sem misturar com o fluxo de verbas.

## Requirements

### Requirement: Authenticated user opens the portfolio hub
A web autenticada SHALL expor a área Carteira em `/carteira`, com o chrome
compartilhado do app-shell. A página MUST carregar o resumo via
`GET /api/v1/investments/summary` e MUST NOT exigir navegação por verbas,
histórico de gastos ou `wealthAllocation` para cumprir o fluxo.

#### Scenario: Owner opens Carteira
- **GIVEN** um usuário autenticado
- **WHEN** ele abre `/carteira`
- **THEN** a página mostra o hub de carteira com título distinto das telas de orçamento
- **AND** a navegação principal marca Carteira como página atual

#### Scenario: Third party cannot open Carteira
- **GIVEN** um visitante sem sessão
- **WHEN** ele tenta abrir `/carteira`
- **THEN** a aplicação não mostra o hub autenticado
- **AND** o fluxo de autenticação permanece o único caminho

### Requirement: Hub shows portfolio totals and positions
O hub SHALL exibir totais de custo, valor atual e P&L, a lista de ações
agregadas por ticker e a lista de CDBs devolvidos pelo resumo. Valores
monetários MUST aparecer como strings decimais com duas casas.

#### Scenario: Portfolio with stocks and CDBs
- **GIVEN** o resumo com `totalCost` "1500.00", `totalCurrent` "1650.00", `totalPnl` "150.00", uma ação "PETR4" e um CDB
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a página mostra esses totais
- **AND** lista a ação "PETR4" e o CDB

#### Scenario: Partial summary is labelled
- **GIVEN** o resumo com `complete` false
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a página indica que o resumo está parcial
- **AND** posições de ação sem cotação não inventam valor atual na UI

#### Scenario: CDB values are labelled as estimated
- **GIVEN** o resumo com um CDB cujo `estimatedValue` é "11250.00"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o valor do CDB aparece rotulado como estimado
- **AND** a UI não apresenta esse valor como líquido de IR ou IOF

### Requirement: Empty portfolio offers registration
Quando o resumo não tem ações nem CDBs, o hub SHALL mostrar um empty state
com ações para cadastrar ação e cadastrar CDB.

#### Scenario: Empty portfolio
- **GIVEN** o resumo com `stocks` [] e `cdbs` []
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a página explica que ainda não há posições
- **AND** oferece controles para cadastrar ação e cadastrar CDB

### Requirement: User registers a stock lot from the hub
O hub SHALL permitir cadastrar um lote de ação (ticker, quantidade, preço
unitário, data de compra) via `POST /api/v1/investments/stocks` e, em
sucesso, atualizar o resumo sem criar lançamento em verba.

#### Scenario: Register stock succeeds
- **GIVEN** o usuário autenticado no hub
- **WHEN** ele cadastra ticker "PETR4", quantidade 100, unitPrice "10.00" e purchaseDate "2026-01-15"
- **THEN** a UI confirma o cadastro e o hub reflete a nova posição após o resumo
- **AND** nenhum fluxo de envelope ou histórico de gasto é aberto

#### Scenario: Register stock validation error
- **GIVEN** o usuário autenticado no hub
- **WHEN** a API responde 400 ao cadastro de ação
- **THEN** a UI mostra o erro sem fechar o formulário de forma silenciosa
- **AND** o resumo anterior permanece visível

### Requirement: User registers a CDB from the hub
O hub SHALL permitir cadastrar um CDB via `POST /api/v1/investments/cdbs`,
escolhendo o indexador: prefixado (principal, taxa anual, início, vencimento)
ou % do CDI (principal, percentual do CDI, início, vencimento). Em sucesso,
MUST atualizar o resumo sem criar lançamento em verba. O prefixado MUST
continuar sendo o padrão do formulário.

#### Scenario: Register CDB succeeds
- **GIVEN** o usuário autenticado no hub
- **WHEN** ele cadastra principal "10000.00", annualRate "0.1250", startDate e maturityDate válidos
- **THEN** a UI confirma o cadastro e o hub reflete o CDB após o resumo
- **AND** o valor estimado do CDB permanece rotulado como estimado

#### Scenario: Register CDI CDB succeeds
- **GIVEN** o usuário autenticado no hub com o indexador "% do CDI" escolhido
- **WHEN** ele informa "110" no campo de percentual do CDI, principal "10000.00" e datas válidas
- **THEN** a UI envia `indexer` "CDI" e `cdiPercent` "110.00", sem `annualRate`
- **AND** o hub reflete o CDB após o resumo, com o valor rotulado como estimado

#### Scenario: Invalid CDI percent blocks the request
- **GIVEN** o formulário com o indexador "% do CDI"
- **WHEN** o usuário informa percentual vazio, zero, negativo ou acima de 300
- **THEN** a UI mostra o erro e não envia o cadastro

#### Scenario: API rejects a start before the CDI series
- **GIVEN** o formulário com o indexador "% do CDI"
- **WHEN** a API responde 400 por início anterior a 2023-01-01
- **THEN** a UI mostra o erro com a data mínima sem fechar o formulário

#### Scenario: Registering does not touch envelopes
- **GIVEN** um usuário com verbas e saldos
- **WHEN** ele cadastra uma ação ou um CDB pela Carteira
- **THEN** a UI não registra gasto nem altera saldo de verba no cliente
- **AND** não navega para telas de orçamento como parte do sucesso

### Requirement: User deletes a position with confirmation
O hub SHALL permitir excluir um lote de ação ou um CDB após confirmação
destrutiva, via DELETE nos endpoints existentes, e atualizar o resumo.

#### Scenario: Delete stock lot
- **GIVEN** um lote de ação visível no hub
- **WHEN** o usuário confirma a exclusão
- **THEN** a UI chama a exclusão do lote e o hub deixa de listá-lo após o resumo
- **AND** o botão de confirmar usa ênfase de risco distinta da ação primária

#### Scenario: Cancel delete
- **GIVEN** o diálogo de exclusão aberto
- **WHEN** o usuário cancela
- **THEN** a posição permanece no hub
- **AND** nenhum DELETE é enviado

### Requirement: Hub labels the CDB indexer
Cada CDB listado no hub MUST indicar o indexador: "110% do CDI" para `CDI`
(com o `cdiPercent` do resumo) e "Prefixado" para os demais. O valor estimado
de um CDB `CDI` MUST continuar rotulado como estimado e bruto de IR e IOF.

#### Scenario: CDI CDB shows its percent
- **GIVEN** o resumo com um CDB `indexer` "CDI" e `cdiPercent` "110.00"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "110% do CDI" e o valor rotulado como estimado

#### Scenario: Prefixed CDB shows its label
- **GIVEN** o resumo com um CDB `indexer` "PREFIXED"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "Prefixado"

### Requirement: Carteira manages the new products
A carteira no web SHALL permitir cadastrar, listar e excluir Tesouro, LCI, LCA, depósitos de poupança, lotes de FII e proventos, com estados de carregamento, vazio e erro, rótulos acessíveis e a data do preço do Tesouro.

#### Scenario: Add a Treasury position
- **WHEN** o titular escolhe um título do catálogo e salva quantidade, preço e data
- **THEN** a posição aparece com valor atual e data do preço

#### Scenario: Save fails
- **WHEN** a API recusa o cadastro
- **THEN** a tela mostra o erro e mantém o que foi digitado

### Requirement: Carteira shows net values, comparison and history
A carteira no web SHALL mostrar bruto e líquido rotulados como estimativa, o simulador de comparação e a evolução mensal (com alternativa textual ao gráfico). Os textos MUST NOT recomendar nem destacar produtos.

#### Scenario: Premium denied
- **WHEN** a API nega o acesso premium
- **THEN** o bruto continua e o líquido, a comparação e a evolução informam que o recurso não está disponível

#### Scenario: History just started
- **GIVEN** só um mês gravado
- **THEN** a tela mostra esse mês e explica que o histórico começa na implantação

### Requirement: Hub offers spreadsheet import
A web SHALL mostrar o botão Importar no hub e no estado vazio da Carteira. Ele abre um diálogo com
os passos numerados: baixar o modelo; (opcional) exportar Movimentação e Negociação em
investidor.b3.com.br (até 12 meses por arquivo); copiar só os lotes; salvar e enviar; conferir e
confirmar. MUST dizer que não pedimos senha da B3 nem da corretora.

#### Scenario: Open from the empty portfolio
- **GIVEN** carteira vazia
- **WHEN** o usuário aciona Importar
- **THEN** o diálogo mostra os passos, o aviso sobre senha, o download do modelo e a escolha de arquivo

### Requirement: Import is reviewed before saving
O diálogo SHALL mostrar a prévia e só gravar após confirmação. Linhas novas vêm marcadas,
duplicadas desmarcadas com aviso (podem ser marcadas) e rejeitadas com o motivo, sem marcação.
Após confirmar, o resumo MUST ser atualizado. Controles e situações MUST funcionar com teclado e
leitor de tela.

#### Scenario: Confirm the preview
- **WHEN** o usuário confirma as linhas marcadas
- **THEN** a tela informa quantos lotes foram criados e o hub os reflete

#### Scenario: File refused
- **WHEN** a API recusa o arquivo
- **THEN** o diálogo mostra o motivo e permite escolher outro

### Requirement: Carteira separates stocks, FIIs and Fiagros
A carteira na web SHALL mostrar Ações, FIIs e Fiagros em grupos separados e rotulados, permitir cadastrar um lote como Fiagro e incluir Fiagros na evolução mensal. Grupo sem posição MUST NOT aparecer como lista vazia. O provento `FII_INCOME` MUST ser rotulado "Rendimento de FII/Fiagro".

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
