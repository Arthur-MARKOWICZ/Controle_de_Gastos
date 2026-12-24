# home-screen-shortcuts Specification

## Purpose

Oferece no Android atalhos fora do app — widget na tela inicial e tile em Quick
Settings — para abrir o lançamento rápido com o mínimo de navegação.

## Requirements

### Requirement: Glance widget lists top envelopes
O aplicativo Android SHALL disponibilizar um widget Jetpack Glance que, com a
pessoa autenticada, mostra até três verbas sugeridas pela API de sugestões e uma
ação explícita de novo gasto. Sem sessão, o widget MUST explicar que é preciso
entrar no aplicativo.

#### Scenario: Authenticated widget shows three suggestions
- **GIVEN** a pessoa está autenticada e a API devolve três verbas sugeridas
- **WHEN** o widget é atualizado
- **THEN** ele exibe o nome das até três verbas
- **AND** cada verba ou a ação "+ gasto" abre o app no lançamento rápido

#### Scenario: Signed-out widget
- **GIVEN** não há sessão no dispositivo
- **WHEN** o widget é exibido
- **THEN** ele pede para abrir o app e entrar
- **AND** não mostra saldos nem valores de gasto

### Requirement: Widget opens quick expense with optional envelope
Tocar numa verba do widget SHALL abrir o aplicativo Android com o fluxo de
lançamento rápido, pré-selecionando aquela verba quando o identificador for
informado. Tocar só em "+ gasto" MUST abrir o lançamento rápido sem forçar
verba além da sugestão padrão da folha.

#### Scenario: Tap suggested envelope
- **GIVEN** o widget mostra "Almoço"
- **WHEN** a pessoa toca em "Almoço"
- **THEN** o app abre a folha de lançamento com "Almoço" selecionada

#### Scenario: Tap generic new expense
- **GIVEN** o widget mostra a ação "+ gasto"
- **WHEN** a pessoa toca nessa ação
- **THEN** o app abre a folha de lançamento rápido

### Requirement: Quick Settings tile opens quick expense
O aplicativo SHALL oferecer um tile de Quick Settings que, ao ser acionado com
a pessoa autenticada, abre o lançamento rápido (mesmo contrato de deep link do
lembrete diário). Sem sessão, MUST abrir o app na superfície de autenticação.

#### Scenario: Tile while signed in
- **GIVEN** a pessoa está autenticada
- **WHEN** ela aciona o tile de Quick Settings do Verbas
- **THEN** o app abre o lançamento rápido

#### Scenario: Tile while signed out
- **GIVEN** não há sessão
- **WHEN** ela aciona o tile
- **THEN** o app abre pedindo autenticação
- **AND** não registra gasto

### Requirement: Android is the validated mobile target
Os requisitos desta capacidade MUST ser validados no emulador ou dispositivo
Android. O projeto KMP MAY preservar stubs iOS, mas este change MUST NOT
declarar widget iOS testado.

#### Scenario: Acceptance on Android emulator
- **GIVEN** um build Android do aplicativo
- **WHEN** o aceite do widget e do tile é executado
- **THEN** a validação ocorre em emulador ou dispositivo Android
- **AND** nenhum artefato desta change afirma que widget iOS foi testado

### Requirement: Atalhos no ícone do aplicativo
O aplicativo Android SHALL oferecer, no toque longo do ícone, "Novo gasto" e "Gasto por voz". Sem sessão, MUST abrir a autenticação sem registrar nada.

#### Scenario: Novo gasto
- **GIVEN** a pessoa está autenticada
- **WHEN** ela toca "Novo gasto" no ícone
- **THEN** o app abre a folha de lançamento rápido

#### Scenario: Gasto por voz
- **GIVEN** a pessoa está autenticada
- **WHEN** ela toca "Gasto por voz"
- **THEN** o app abre o ditado e depois a folha preenchida

#### Scenario: Sem sessão
- **WHEN** um atalho é tocado sem sessão
- **THEN** o app pede autenticação

### Requirement: Widget de saldo das verbas
O aplicativo Android SHALL oferecer um widget de tela inicial com o disponível no mês corrente de até quatro verbas de limite que a pessoa possui ou compartilha, em BRL. Tocar numa verba MUST abrir o lançamento rápido nela.

#### Scenario: Proprietário e participante
- **GIVEN** a pessoa tem "Mercado" e participa de "Casa"
- **WHEN** o widget atualiza
- **THEN** mostra o disponível das duas como a API devolve, ex. "120.00" e "-15.50"

#### Scenario: Verba de terceiro
- **GIVEN** uma verba não pertence à pessoa nem é compartilhada com ela
- **WHEN** o widget atualiza
- **THEN** ela não aparece

#### Scenario: Toque numa verba
- **WHEN** a pessoa toca "Mercado" no widget
- **THEN** a folha abre com "Mercado" selecionada

### Requirement: Widget de saldo não exibe valores indevidos
O widget SHALL remover valores e nomes ao sair da conta ou excluí-la, MUST NOT mostrar valores quando a consulta falhar e SHALL ficar disponível apenas na tela inicial. O widget de sugestões MUST também ser limpo ao sair.

#### Scenario: Logout
- **GIVEN** os widgets mostram verbas
- **WHEN** a pessoa sai da conta
- **THEN** eles passam a pedir que entre, sem nomes nem valores

#### Scenario: Sem rede
- **WHEN** a consulta falha
- **THEN** o widget de saldo diz que não foi possível atualizar e não mostra valores

#### Scenario: Lançamento no app
- **WHEN** a pessoa registra um gasto pelo app
- **THEN** o widget de saldo é atualizado
