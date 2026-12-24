# stock-import Specification

## Purpose

Permite que o titular cadastre vários lotes de ações e FIIs de uma vez, a partir de uma
planilha-modelo que ele preenche, revisa e confirma.

## Requirements

### Requirement: Titular downloads the template
A API SHALL entregar ao usuário autenticado um xlsx com os cabeçalhos `ticker`, `quantidade`,
`preco_unitario`, `data_compra`, `tipo` e `exemplo` na primeira aba, uma linha de exemplo marcada
`exemplo=sim` e instruções curtas em outra aba. O modelo MUST NOT conter dados de ninguém.

#### Scenario: Download the template
- **WHEN** um usuário autenticado pede o modelo
- **THEN** recebe um xlsx com esses cabeçalhos e a linha de exemplo

#### Scenario: Untouched template
- **WHEN** o titular envia o modelo sem preencher
- **THEN** a prévia não traz nenhum lote nem rejeição

### Requirement: Preview does not store anything
A API SHALL ler a primeira aba do arquivo enviado e devolver, para cada linha preenchida, o número
da linha e a situação `NEW`, `DUPLICATE` ou `REJECTED` (com motivo). Linhas vazias e com
`exemplo=sim` MUST ser ignoradas. A prévia MUST NOT gravar lotes.

#### Scenario: Valid and invalid lines
- **GIVEN** uma linha "PETR4", 100, "38.47", 2026-11-03 e outra com quantidade 0
- **WHEN** o titular pede a prévia
- **THEN** a primeira vem `NEW` e a segunda `REJECTED` com motivo
- **AND** a listagem de lotes não muda

### Requirement: Lines follow the manual registration rules
Cada linha MUST seguir as regras de ticker, quantidade, preço (até duas casas, maior que zero) e
data (até hoje em America/Sao_Paulo) do cadastro manual. `tipo` vazio MUST ser ação; só `acao`,
`ação`, `fii` e `fiagro` são aceitos, sem diferenciar maiúsculas.

#### Scenario: Excel cell types
- **WHEN** a data vem como célula de data ou texto `YYYY-MM-DD` e o preço como número ou texto com ponto ou vírgula decimal
- **THEN** a linha é aceita com o mesmo valor

#### Scenario: Price with three decimals
- **WHEN** o preço é 38.475
- **THEN** a linha é `REJECTED`, sem arredondar

#### Scenario: FII and unknown type
- **WHEN** uma linha tem `tipo` "FII" e outra "etf"
- **THEN** a primeira é um lote de FII e a segunda é `REJECTED`

#### Scenario: Fiagro type
- **WHEN** uma linha tem `tipo` "Fiagro"
- **THEN** a linha é um lote de Fiagro

### Requirement: Duplicates are flagged
Uma linha válida SHALL ser `DUPLICATE` quando existe lote do titular com o mesmo ticker,
quantidade, preço e data. Cada lote existente MUST marcar no máximo uma linha. Linhas iguais
entre si, sem lote correspondente, são compras distintas.

#### Scenario: Same file sent again
- **GIVEN** um arquivo já importado
- **WHEN** o titular pede a prévia de novo
- **THEN** todas as linhas vêm `DUPLICATE`

#### Scenario: Two equal fills, one already registered
- **GIVEN** um lote igual a duas linhas do arquivo
- **WHEN** o titular pede a prévia
- **THEN** uma vem `DUPLICATE` e a outra `NEW`

#### Scenario: Another user's lot is not a duplicate
- **GIVEN** só o usuário B tem um lote igual
- **WHEN** o titular A pede a prévia
- **THEN** a linha vem `NEW`

### Requirement: Confirmation creates the chosen lots
A API SHALL criar, em uma única transação, os lotes enviados na confirmação, revalidando cada um.
Um lote duplicado MUST ser ignorado, a menos que venha com aceite explícito de duplicado. A
resposta MUST informar quantos foram criados e ignorados. Nenhum lançamento em verba é criado.

#### Scenario: Confirm new and accepted duplicate
- **WHEN** o titular confirma uma linha nova e uma duplicada com aceite
- **THEN** os dois lotes são criados

#### Scenario: Confirmation repeated
- **WHEN** a mesma confirmação sem aceite de duplicado chega duas vezes, ainda que ao mesmo tempo
- **THEN** os lotes são criados uma única vez

#### Scenario: Invalid line at confirmation
- **WHEN** a confirmação traz um lote inválido
- **THEN** a API responde 400 e nenhum lote é criado

### Requirement: Match-only lines are never created
Uma linha da confirmação com `matchOnly` SHALL servir só para o casamento de duplicados: MUST NOT
ser criada, ainda que não exista lote correspondente, e não entra na contagem de ignorados. Os
clientes enviam assim as duplicadas desmarcadas.

#### Scenario: Unchecked duplicate with an equal new line
- **GIVEN** um lote igual a duas linhas do arquivo
- **WHEN** o titular confirma só a nova, e a duplicada vai com `matchOnly`
- **THEN** um lote é criado e nenhum é informado como ignorado

#### Scenario: Matched lot deleted after the preview
- **GIVEN** uma duplicada enviada com `matchOnly`
- **WHEN** o lote existente é excluído antes da confirmação
- **THEN** a linha `matchOnly` não é criada

### Requirement: File limits and errors
A API MUST recusar, sem gravar nada, arquivo acima de 512 KB, com mais de 500 linhas de dados,
que se expanda além de um limite seguro, que não seja xlsx, que tenha conteúdo corrompido ou que não tenha as quatro colunas
obrigatórias, com mensagem que diga o motivo.

#### Scenario: Oversized file
- **WHEN** o arquivo passa de 512 KB
- **THEN** a API responde 413

#### Scenario: Too many lines or wrong file
- **WHEN** o arquivo tem 501 linhas preenchidas, é um CSV ou não tem a coluna `ticker`
- **THEN** a API responde 400 com o motivo

### Requirement: Import is private to the titular
Os três endpoints MUST exigir autenticação e agir só sobre a carteira do usuário autenticado. O
arquivo MUST NOT ser retido, e nome de arquivo, ticker, quantidade e valores MUST NOT ir para
logs.

#### Scenario: Unauthenticated
- **WHEN** uma chamada sem autenticação pede modelo, prévia ou confirmação
- **THEN** a API responde 401

#### Scenario: Envelope participant
- **GIVEN** B participa de uma verba de A
- **WHEN** B confirma uma importação
- **THEN** os lotes entram só na carteira de B
