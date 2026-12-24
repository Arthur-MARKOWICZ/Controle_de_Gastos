# Spec Delta

## ADDED Requirements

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
