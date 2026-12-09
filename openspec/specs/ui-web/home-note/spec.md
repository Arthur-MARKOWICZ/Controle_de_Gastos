# ui-web/home-note Specification

## Purpose

Mostra na visão geral do web um card de anotação livre, carregado da API e
salvo automaticamente, para a pessoa deixar lembretes na tela inicial.

## Requirements

### Requirement: Card de anotações na visão geral
A visão geral do web SHALL exibir um card "Anotações" com um campo de texto rotulado, preenchido com a nota do usuário vinda da API. O card MUST aparecer mesmo sem nota, com o campo vazio e uma dica de uso.

#### Scenario: Usuário com nota
- **GIVEN** um usuário com a nota "Pagar IPTU dia 10"
- **WHEN** ele abre a visão geral
- **THEN** o campo do card "Anotações" mostra "Pagar IPTU dia 10"

#### Scenario: Usuário sem nota
- **GIVEN** um usuário que nunca gravou uma nota
- **WHEN** ele abre a visão geral
- **THEN** o card mostra o campo vazio com uma dica de que ele aceita qualquer texto

#### Scenario: Falha ao carregar
- **WHEN** a API recusa ou falha na leitura da nota
- **THEN** o card mostra um erro com ação de tentar de novo
- **AND** o resto da visão geral continua usável

### Requirement: Salvamento automático com estado visível
O card SHALL salvar a nota sozinho depois que a pessoa para de digitar, sem botão de salvar, e MUST mostrar em texto o estado atual: salvando, salvo ou erro. O estado MUST NOT depender só de cor.

#### Scenario: Digitar e esperar
- **GIVEN** o card aberto com a nota "A"
- **WHEN** o usuário digita "AB" e para de digitar
- **THEN** a API recebe a gravação de "AB"
- **AND** o card mostra "Salvo" ao receber a confirmação

#### Scenario: Digitação contínua
- **WHEN** o usuário digita vários caracteres em sequência rápida
- **THEN** o cliente não envia uma gravação por tecla

#### Scenario: Gravação recusada
- **WHEN** a API recusa ou falha na gravação
- **THEN** o card mostra o estado de erro em texto
- **AND** o texto digitado permanece no campo, sem ser apagado ou trocado pela versão do servidor

#### Scenario: Sair da página com texto pendente
- **GIVEN** texto digitado ainda não enviado
- **WHEN** o usuário navega para outra página
- **THEN** o cliente tenta enviar a gravação pendente antes de descartar o texto

### Requirement: Limite de caracteres no card
O card SHALL limitar o campo a 2.000 caracteres e mostrar um contador de caracteres restantes, de forma que a pessoa nunca perca texto por exceder o limite da API.

#### Scenario: Chegando ao limite
- **WHEN** o texto chega a 2.000 caracteres
- **THEN** o campo não aceita mais caracteres
- **AND** o contador indica que o limite foi atingido

### Requirement: Acessibilidade do card
O campo SHALL ter rótulo associado, ser alcançável por teclado e anunciar a mudança de estado de salvamento a leitores de tela.

#### Scenario: Leitor de tela
- **WHEN** o estado muda de "Salvando" para "Salvo"
- **THEN** a região de estado anuncia o novo texto sem mover o foco
