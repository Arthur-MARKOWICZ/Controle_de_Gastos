# Spec Delta

## ADDED Requirements

### Requirement: Web travel form
A web SHALL permitir criar viagem em Verbas com nome, moeda, valor planejado e datas, sendo só o nome obrigatório e `BRL` a moeda inicial. O formulário MUST explicar que a viagem não usa a renda mensal e que a moeda não muda depois do primeiro gasto. Na edição, a moeda travada SHALL aparecer desabilitada com o motivo.

#### Scenario: Criar sem planejado
- **WHEN** a pessoa informa só o nome e confirma
- **THEN** a viagem é criada e aparece em Verbas

#### Scenario: Moeda travada
- **GIVEN** uma viagem com gastos
- **WHEN** o proprietário abre a edição
- **THEN** a moeda aparece desabilitada, com texto que explica o motivo

#### Scenario: Erro da API
- **WHEN** a API recusa um campo
- **THEN** o erro de moeda aparece no campo da moeda, os demais no topo do formulário, e os dados digitados permanecem

### Requirement: Web travel card
O card de viagem SHALL mostrar total gasto na moeda da viagem, período quando informado e "Registrar gasto" como ação principal. Com planejado, SHALL mostrar o progresso e, em texto, quanto resta ou quanto passou. Sem planejado, MUST NOT mostrar barra de progresso. Os totais de seção em reais MUST NOT incluir viagens.

#### Scenario: Acima do planejado
- **GIVEN** uma viagem em EUR com planejado "1500.00" e gasto "1720.00"
- **WHEN** o card é exibido
- **THEN** mostra € 1.720,00 de € 1.500,00 e o texto "Passou € 220,00 do planejado", sem depender só da cor
- **AND** "Registrar gasto" continua disponível

#### Scenario: Sem planejado
- **GIVEN** uma viagem em BRL com gasto "2300.00" e sem planejado
- **WHEN** o card é exibido
- **THEN** mostra R$ 2.300,00 gastos, sem barra nem texto de restante

#### Scenario: Participante
- **WHEN** um participante vê o card
- **THEN** não há ações de editar, arquivar nem gerenciar participantes

#### Scenario: Lançar na moeda da viagem
- **GIVEN** uma viagem em EUR
- **WHEN** a pessoa abre o registro de gasto
- **THEN** o campo de valor e a prévia usam o símbolo do euro e o gasto é enviado em EUR

### Requirement: Web history shows currency subtotals
O histórico, a linha do tempo e seus totais por dia SHALL mostrar cada valor na própria moeda e, havendo gastos em outras moedas, um subtotal por moeda separado do total em reais.

#### Scenario: Período com duas moedas
- **GIVEN** total de "1000.00" em BRL e "200.00" em EUR no período
- **WHEN** a pessoa abre o histórico
- **THEN** vê R$ 1.000,00 e, separado, € 200,00

#### Scenario: Só reais
- **WHEN** o período não tem outra moeda
- **THEN** nenhum subtotal extra aparece
