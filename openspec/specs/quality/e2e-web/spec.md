# e2e-web Specification

## Purpose

Garante que as jornadas críticas de um usuário real na Web continuem funcionando de ponta a ponta, do navegador ao banco de dados, antes de uma mudança chegar à `main`.

## Requirements

### Requirement: Critical journeys run against the real stack
A verificação E2E SHALL exercitar a Web no navegador contra a API e o PostgreSQL reais, partindo de um banco sem dados de usuários, e MUST NOT substituir a API por respostas simuladas.

#### Scenario: Execução limpa
- **WHEN** a verificação E2E roda
- **THEN** os dados usados são criados pela própria execução, sem depender de contas preexistentes

### Requirement: Registration and login journey
A suíte SHALL cobrir cadastro, login, saída e recusa de credencial inválida.

#### Scenario: Cadastro e novo login
- **WHEN** um visitante cria uma conta, sai e entra de novo com a mesma senha
- **THEN** vê a própria área autenticada

#### Scenario: Senha errada
- **WHEN** alguém tenta entrar com senha incorreta
- **THEN** vê uma mensagem de erro e continua fora da área autenticada

### Requirement: Income, envelope and expense journey
A suíte SHALL cobrir a configuração de renda, a criação de verba e o registro de gasto com atualização de saldo e ritmo.

#### Scenario: Gasto atualiza saldo e ritmo
- **GIVEN** renda de "5000.00" e uma verba de limite de "1000.00"
- **WHEN** o proprietário registra um gasto de "100.00"
- **THEN** a verba passa a mostrar saldo de "900.00" e o indicador de ritmo

### Requirement: Sharing and settlement journey
A suíte SHALL cobrir o compartilhamento e o acerto entre duas contas em sessões de navegador separadas, incluindo a negação de acesso a um terceiro.

#### Scenario: Participante registra gasto e o proprietário vê
- **GIVEN** um proprietário que convidou um participante com conta verificada
- **WHEN** o participante registra um gasto na verba
- **THEN** o proprietário vê o gasto e o saldo atualizado

#### Scenario: Acerto entre os dois
- **GIVEN** gastos que geram dívida entre proprietário e participante
- **WHEN** o credor registra o recebimento
- **THEN** o período aparece como acertado

#### Scenario: Terceiro não acessa
- **WHEN** uma terceira conta, não convidada, abre a Web
- **THEN** a verba compartilhada não aparece para ela

### Requirement: Account deletion journey
A suíte SHALL cobrir a exclusão da própria conta pela interface.

#### Scenario: Conta excluída não entra mais
- **WHEN** o titular confirma a exclusão com a senha atual
- **THEN** a sessão é encerrada
- **AND** um novo login com a mesma credencial é recusado

### Requirement: Desktop and mobile viewports
Todas as jornadas SHALL ser executadas no Chromium em viewport de desktop e de celular.

#### Scenario: Quebra só no celular
- **WHEN** uma jornada falha apenas no viewport de celular
- **THEN** a verificação reprova indicando o perfil que falhou

### Requirement: E2E gates the pull request
O workflow de pull request SHALL executar a verificação E2E e MUST reprovar o portão obrigatório quando ela falhar ou não concluir.

#### Scenario: Jornada quebrada
- **WHEN** uma jornada falha em um pull request
- **THEN** o portão obrigatório reprova e o merge fica bloqueado

### Requirement: Failure evidence published
Quando a verificação E2E falhar, o CI SHALL publicar como artefato o relatório, o trace, a captura de tela e os logs dos serviços. A execução MUST usar apenas dados e segredos de teste.

#### Scenario: Depuração de falha
- **WHEN** o job E2E reprova
- **THEN** a execução disponibiliza os artefatos para download
