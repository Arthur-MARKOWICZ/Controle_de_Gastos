# carteira Specification

## Purpose

Oferece no Android autenticado a área Carteira, alcançável por Mais, com o
mesmo hub de resumo, cadastro e exclusão isolado do orçamento de verbas.

## Requirements

### Requirement: Authenticated user reaches Carteira from Mais
O Android autenticado SHALL expor Carteira a partir de Mais, sem adicionar
item à barra inferior. A tela MUST carregar o resumo via
`GET /api/v1/investments/summary` e MUST NOT exigir o fluxo de verbas para
cadastrar ou consultar posições.

#### Scenario: Open Carteira from Mais
- **GIVEN** um usuário autenticado na tela Mais
- **WHEN** ele abre Carteira
- **THEN** o aplicativo mostra o hub de carteira
- **AND** a barra inferior continua com os mesmos cinco destinos de primeiro nível

#### Scenario: Bottom bar labels still fit
- **GIVEN** um dispositivo com largura 360 dp
- **WHEN** a barra inferior é exibida com Carteira disponível em Mais
- **THEN** os rótulos da barra inferior cabem sem ellipsis
- **AND** Carteira não aparece como sexto item da barra

#### Scenario: Third party cannot open Carteira
- **GIVEN** um visitante sem sessão
- **WHEN** o aplicativo está na tela de entrar
- **THEN** Carteira não está acessível
- **AND** Mais autenticado não é exibido

### Requirement: Hub shows portfolio totals and positions
O hub SHALL exibir totais de custo, valor atual e P&L, ações por ticker e
CDBs do resumo. Valores monetários MUST usar strings decimais com duas casas.

#### Scenario: Portfolio with positions
- **GIVEN** o resumo com `totalCurrent` "1650.00", uma ação "PETR4" e um CDB
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a tela mostra o total "1650.00"
- **AND** lista a ação e o CDB

#### Scenario: Partial summary is labelled
- **GIVEN** o resumo com `complete` false
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a tela indica que o resumo está parcial

#### Scenario: CDB values are labelled as estimated
- **GIVEN** o resumo com um CDB de `estimatedValue` "11250.00"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o valor aparece rotulado como estimado
- **AND** a UI não apresenta o valor como líquido de IR ou IOF

### Requirement: Empty portfolio offers registration
Carteira vazia SHALL mostrar empty state com ações para cadastrar ação e
cadastrar CDB.

#### Scenario: Empty portfolio
- **GIVEN** o resumo com listas vazias
- **WHEN** o usuário autenticado abre Carteira
- **THEN** a tela explica que ainda não há posições
- **AND** oferece cadastrar ação e cadastrar CDB

### Requirement: User registers positions from the hub
O hub SHALL permitir cadastrar ação e CDB pelos endpoints existentes e, em
sucesso, atualizar o resumo sem abrir fluxos de verba ou gasto. No CDB, o
cadastro MUST permitir escolher entre prefixado (taxa anual) e % do CDI,
mantendo o prefixado como padrão.

#### Scenario: Register stock succeeds
- **GIVEN** o usuário autenticado no hub
- **WHEN** ele cadastra uma ação válida
- **THEN** o hub reflete a posição após o resumo
- **AND** nenhum lançamento de verba é iniciado na UI

#### Scenario: Register CDB succeeds
- **GIVEN** o usuário autenticado no hub
- **WHEN** ele cadastra um CDB válido
- **THEN** o hub reflete o CDB após o resumo
- **AND** o valor estimado permanece rotulado como estimado

#### Scenario: Register CDI CDB succeeds
- **GIVEN** o usuário autenticado no hub com o indexador "% do CDI" escolhido
- **WHEN** ele informa "110" de percentual do CDI, principal e datas válidas
- **THEN** o aplicativo envia `indexer` "CDI" e `cdiPercent` "110.00", sem `annualRate`
- **AND** o hub reflete o CDB após o resumo, com o valor rotulado como estimado

#### Scenario: Invalid CDI percent blocks the request
- **GIVEN** o formulário com o indexador "% do CDI"
- **WHEN** o usuário informa percentual vazio, zero, negativo ou acima de 300
- **THEN** a tela mostra o erro e não envia o cadastro

#### Scenario: Envelope participant still manages own portfolio
- **GIVEN** um usuário que só participa de verbas de outra pessoa e tem carteira vazia
- **WHEN** ele abre Carteira e cadastra uma ação
- **THEN** o cadastro vale para a carteira dele
- **AND** a UI não oferece a carteira do dono das verbas compartilhadas

### Requirement: User deletes a position with confirmation
Excluir lote ou CDB MUST pedir confirmação com ênfase de risco e, se
confirmado, chamar o DELETE correspondente e atualizar o hub.

#### Scenario: Delete CDB with confirmation
- **GIVEN** um CDB visível no hub
- **WHEN** o usuário confirma a exclusão
- **THEN** o hub deixa de listá-lo após o resumo
- **AND** o botão confirmar usa ênfase de risco distinta da ação primária

#### Scenario: Cancel delete
- **GIVEN** a confirmação de exclusão aberta
- **WHEN** o usuário cancela
- **THEN** a posição permanece
- **AND** nenhum DELETE é enviado

### Requirement: Hub labels the CDB indexer
Cada CDB listado no hub MUST indicar o indexador: "110% do CDI" para `CDI`
(com o `cdiPercent` do resumo) e "Prefixado" para os demais, mantendo o valor
estimado rotulado como estimado.

#### Scenario: CDI CDB shows its percent
- **GIVEN** o resumo com um CDB `indexer` "CDI" e `cdiPercent` "110.00"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "110% do CDI" e o valor rotulado como estimado

#### Scenario: Prefixed CDB shows its label
- **GIVEN** o resumo com um CDB `indexer` "PREFIXED"
- **WHEN** o usuário autenticado abre Carteira
- **THEN** o item mostra "Prefixado"

### Requirement: Carteira manages the new products
A carteira no Android SHALL permitir cadastrar, listar e excluir Tesouro, LCI, LCA, depósitos de poupança, lotes de FII e proventos, com estados de carregamento, vazio e erro, rótulos acessíveis e a data do preço do Tesouro.

#### Scenario: Add a Treasury position
- **WHEN** o titular escolhe um título do catálogo e salva quantidade, preço e data
- **THEN** a posição aparece com valor atual e data do preço

#### Scenario: Save fails
- **WHEN** a API recusa o cadastro
- **THEN** a tela mostra o erro e mantém o que foi digitado

### Requirement: Carteira shows net values, comparison and history
A carteira no Android SHALL mostrar bruto e líquido rotulados como estimativa, o simulador de comparação e a evolução mensal (com alternativa textual ao gráfico). Os textos MUST NOT recomendar nem destacar produtos.

#### Scenario: Premium denied
- **WHEN** a API nega o acesso premium
- **THEN** o bruto continua e o líquido, a comparação e a evolução informam que o recurso não está disponível

#### Scenario: History just started
- **GIVEN** só um mês gravado
- **THEN** a tela mostra esse mês e explica que o histórico começa na implantação

### Requirement: Hub offers spreadsheet import
O Android SHALL mostrar o botão Importar no hub e no estado vazio da Carteira. Ele abre um diálogo com
os passos numerados: baixar o modelo; (opcional) exportar Movimentação e Negociação em
investidor.b3.com.br (até 12 meses por arquivo); copiar só os lotes; salvar e enviar; conferir e
confirmar. MUST dizer que não pedimos senha da B3 nem da corretora.

#### Scenario: Open from the empty portfolio
- **GIVEN** carteira vazia
- **WHEN** o usuário aciona Importar
- **THEN** o diálogo mostra os passos, o aviso sobre senha, o download do modelo e a escolha de arquivo

### Requirement: Import is reviewed before saving
A tela de importação SHALL mostrar a prévia e só gravar após confirmação. Linhas novas vêm marcadas,
duplicadas desmarcadas com aviso (podem ser marcadas) e rejeitadas com o motivo, sem marcação.
Após confirmar, o resumo MUST ser atualizado. Controles e situações MUST ter rótulo para
leitor de tela.

#### Scenario: Confirm the preview
- **WHEN** o usuário confirma as linhas marcadas
- **THEN** a tela informa quantos lotes foram criados e o hub os reflete

#### Scenario: File refused
- **WHEN** a API recusa o arquivo
- **THEN** a tela mostra o motivo e permite escolher outro

### Requirement: Template is delivered through the system share sheet
O Android SHALL entregar o modelo pelo compartilhamento do sistema e escolher o arquivo preenchido
pelo seletor do sistema, sem pedir permissão de armazenamento.

#### Scenario: Cancel the picker
- **WHEN** o usuário fecha o seletor sem escolher arquivo
- **THEN** nada é enviado e o fluxo continua aberto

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
