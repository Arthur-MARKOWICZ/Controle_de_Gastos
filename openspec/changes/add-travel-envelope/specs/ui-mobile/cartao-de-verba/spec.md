# Spec Delta

## ADDED Requirements

### Requirement: Formulário de viagem no Android
O Android SHALL permitir criar e editar viagem com nome, moeda, valor planejado e datas, sendo só o nome obrigatório e `BRL` a moeda inicial. O formulário MUST explicar que a viagem não usa a renda mensal e que a moeda não muda depois do primeiro gasto.

#### Scenario: Criar sem planejado
- **WHEN** a pessoa informa só o nome e confirma
- **THEN** a viagem é criada e aparece na lista de verbas

#### Scenario: Moeda travada
- **GIVEN** uma viagem com gastos
- **WHEN** o proprietário abre a edição
- **THEN** a moeda aparece desabilitada, com texto que explica o motivo

#### Scenario: Falha ao salvar
- **WHEN** a API recusa ou a rede falha
- **THEN** a mensagem aparece e os dados digitados permanecem

### Requirement: Card de viagem no Android
O card SHALL mostrar o total gasto na moeda da viagem, o período quando informado e "Registrar" como ação primária. Com planejado, SHALL mostrar o progresso e, em texto, quanto resta ou quanto passou. Sem planejado, MUST NOT mostrar barra de progresso.

#### Scenario: Acima do planejado
- **GIVEN** uma viagem em EUR com planejado "1500.00" e gasto "1720.00"
- **WHEN** o card é exibido
- **THEN** mostra € 1.720,00 de € 1.500,00 e o texto "Passou € 220,00 do planejado"
- **AND** "Registrar" continua disponível

#### Scenario: Sem planejado
- **GIVEN** uma viagem sem planejado
- **WHEN** o card é exibido
- **THEN** mostra só o total gasto

#### Scenario: Participante
- **WHEN** um participante abre "Mais" no card
- **THEN** não há editar, encerrar nem gerenciar participantes

### Requirement: Lançamento e histórico na moeda da viagem
Ao lançar em uma viagem, o Android SHALL usar o símbolo da moeda dela no valor e na prévia e enviar o gasto nessa moeda. Histórico e linha do tempo SHALL mostrar cada valor na própria moeda, com subtotal por moeda separado do total em reais.

#### Scenario: Gasto em euro
- **GIVEN** uma viagem em EUR selecionada na folha de lançamento
- **WHEN** a pessoa digita 40,00 e confirma
- **THEN** o gasto é enviado como "40.00" em EUR

#### Scenario: Trocar de verba na folha
- **GIVEN** um valor digitado com uma verba em BRL selecionada
- **WHEN** a pessoa troca para uma viagem em EUR
- **THEN** o número é mantido e o símbolo passa a ser o do euro, sem conversão

#### Scenario: Histórico com duas moedas
- **GIVEN** gastos em BRL e em EUR no período
- **WHEN** a pessoa abre o histórico
- **THEN** o subtotal em euro aparece separado do total em reais
