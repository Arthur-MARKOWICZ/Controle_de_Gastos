# ui-mobile/home-note Specification

## Purpose

Mostra na home do Android um card de anotação livre, igual ao do web: mesma
nota da API, salva automaticamente, para o usuário ver o lembrete em qualquer
dispositivo.

## Requirements

### Requirement: Card de anotações na home
A home do Android SHALL exibir um card "Anotações" com um campo de texto preenchido com a nota do usuário vinda da API, a mesma lida pelo web. O card MUST aparecer mesmo sem nota, com o campo vazio e uma dica de uso.

#### Scenario: Nota gravada no web aparece no celular
- **GIVEN** uma nota "Pagar IPTU dia 10" gravada pelo mesmo usuário no web
- **WHEN** ele abre a home no Android
- **THEN** o campo do card mostra "Pagar IPTU dia 10"

#### Scenario: Usuário sem nota
- **GIVEN** um usuário que nunca gravou uma nota
- **WHEN** ele abre a home
- **THEN** o card mostra o campo vazio com uma dica de uso

#### Scenario: Falha ao carregar
- **WHEN** a leitura da nota falha
- **THEN** o card mostra um erro com ação de tentar de novo
- **AND** o resto da home continua usável

### Requirement: Salvamento automático com estado visível
O card SHALL salvar a nota sozinho depois que a pessoa para de digitar e MUST mostrar em texto o estado: salvando, salvo ou erro. O estado MUST NOT depender só de cor.

#### Scenario: Digitar e esperar
- **GIVEN** o card aberto com a nota "A"
- **WHEN** o usuário digita "AB" e para de digitar
- **THEN** a API recebe a gravação de "AB" e o card mostra "Salvo"

#### Scenario: Gravação recusada
- **WHEN** a API recusa ou falha na gravação
- **THEN** o card mostra o estado de erro em texto
- **AND** o texto digitado permanece no campo

#### Scenario: Sair da tela ou fechar o app com texto pendente
- **GIVEN** texto digitado ainda não enviado
- **WHEN** o usuário sai da home
- **THEN** o app tenta enviar a gravação pendente antes de descartar o texto

### Requirement: Limite de caracteres e teclado
O card SHALL limitar o campo a 2.000 caracteres com contador, e o teclado aberto MUST NOT cobrir o campo em edição.

#### Scenario: Chegando ao limite
- **WHEN** o texto chega a 2.000 caracteres
- **THEN** o campo não aceita mais caracteres e o contador indica o limite

#### Scenario: Teclado aberto
- **WHEN** o usuário toca no campo e o teclado aparece
- **THEN** o campo continua visível acima do teclado

### Requirement: Acessibilidade do card
O campo SHALL ter descrição de acessibilidade, área de toque de pelo menos 48dp e anunciar a mudança de estado de salvamento ao TalkBack.

#### Scenario: TalkBack
- **WHEN** o estado muda para "Salvo"
- **THEN** o novo estado é anunciado sem mover o foco
