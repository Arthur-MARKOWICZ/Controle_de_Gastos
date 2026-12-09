# identity/home-note Specification

## Purpose

Guarda uma anotação de texto livre por usuário na API, para que a mesma nota
apareça no web e no Android. A nota é pessoal: só o dono lê e escreve.

## Requirements

### Requirement: Ler a nota do usuário autenticado
O sistema SHALL devolver a nota do usuário autenticado com `text` e `updatedAt`. Quem nunca gravou uma nota MUST receber `text` vazio e `updatedAt` nulo, sem erro.

#### Scenario: Usuário com nota gravada
- **GIVEN** um usuário que gravou o texto "Pagar IPTU dia 10"
- **WHEN** ele consulta a própria nota
- **THEN** a resposta traz `text` "Pagar IPTU dia 10" e o `updatedAt` da última gravação

#### Scenario: Usuário sem nota
- **GIVEN** um usuário que nunca gravou uma nota
- **WHEN** ele consulta a própria nota
- **THEN** a resposta traz `text` vazio e `updatedAt` nulo
- **AND** nenhuma linha é criada só pela leitura

### Requirement: Gravar a nota substituindo o texto inteiro
O sistema SHALL gravar o texto recebido como a nota completa do usuário, substituindo a anterior. A última gravação MUST vencer, sem merge entre dispositivos. Texto vazio MUST ser aceito e limpa a nota.

#### Scenario: Primeira gravação
- **GIVEN** um usuário sem nota
- **WHEN** ele grava "Revisar fatura do cartão"
- **THEN** a resposta traz esse texto e um `updatedAt` preenchido
- **AND** uma consulta seguinte devolve o mesmo texto

#### Scenario: Substituir a nota
- **GIVEN** um usuário com a nota "A"
- **WHEN** ele grava "B"
- **THEN** a nota passa a ser "B" e "A" não é mais devolvida

#### Scenario: Limpar a nota
- **GIVEN** um usuário com uma nota gravada
- **WHEN** ele grava texto vazio
- **THEN** a consulta seguinte devolve `text` vazio

#### Scenario: Duas gravações concorrentes
- **GIVEN** a mesma conta gravando "web" no navegador e "celular" no Android
- **WHEN** a API recebe as duas gravações, uma após a outra
- **THEN** a nota final é o texto da gravação processada por último

### Requirement: Limite de tamanho da nota
O sistema SHALL recusar uma nota com mais de 2.000 caracteres e MUST manter a nota anterior intacta. Texto ausente (campo nulo) MUST ser recusado como inválido.

#### Scenario: Nota no limite
- **WHEN** o usuário grava um texto de exatamente 2.000 caracteres
- **THEN** a gravação é aceita

#### Scenario: Nota acima do limite
- **GIVEN** um usuário com a nota "A"
- **WHEN** ele grava um texto de 2.001 caracteres
- **THEN** a requisição é recusada como inválida
- **AND** a nota continua "A"

#### Scenario: Texto ausente
- **WHEN** o usuário envia a gravação sem o campo de texto
- **THEN** a requisição é recusada como inválida

### Requirement: A nota é privada do dono
O sistema SHALL exigir autenticação para ler e gravar a nota e MUST operar apenas sobre a nota do usuário autenticado. Participantes de verbas compartilhadas e terceiros NEVER têm acesso à nota de outra pessoa, e a API não recebe identificador de dono.

#### Scenario: Sem autenticação
- **WHEN** uma requisição sem sessão válida lê ou grava a nota
- **THEN** a API responde como não autenticada e nada é lido nem alterado

#### Scenario: Participante de verba compartilhada
- **GIVEN** a usuária Ana, dona de uma verba compartilhada com Bruno, e uma nota gravada por Ana
- **WHEN** Bruno consulta a própria nota
- **THEN** a resposta traz apenas a nota de Bruno e nunca o texto de Ana

#### Scenario: Gravação de terceiro não altera a nota alheia
- **GIVEN** Ana com a nota "A" e Bruno com a nota "B"
- **WHEN** Bruno grava "C"
- **THEN** a nota de Ana continua "A"

### Requirement: Nota nos direitos do titular
O sistema SHALL incluir a nota na exportação de dados do titular e MUST apagá-la quando a conta for excluída. O conteúdo da nota MUST NOT aparecer em logs.

#### Scenario: Exportação inclui a nota
- **GIVEN** um titular com a nota "Pagar IPTU dia 10"
- **WHEN** ele solicita a exportação dos seus dados
- **THEN** a exportação traz a nota e seu `updatedAt`

#### Scenario: Exportação sem nota
- **GIVEN** um titular que nunca gravou uma nota
- **WHEN** ele solicita a exportação dos seus dados
- **THEN** a exportação não inventa uma nota

#### Scenario: Exclusão da conta
- **GIVEN** um titular com uma nota gravada
- **WHEN** ele conclui a exclusão da conta
- **THEN** a nota deixa de existir no armazenamento
