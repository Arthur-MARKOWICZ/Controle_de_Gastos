# budget-split Specification

## Purpose
Fluxo Android opcional para escolher um modelo de divisão, editar percentuais, revisar e criar as verbas.

## Requirements

### Requirement: Android offers an optional income split flow
O Android SHALL oferecer "Dividir minha renda" na tela de Verbas e, depois de salvar a renda, convidar para o fluxo quem não tem verba própria (desconsideradas "Sem categoria" e viagens). O fluxo MUST poder ser fechado ou pulado em qualquer passo sem criar nada. Sem renda cadastrada, MUST levar primeiro ao cadastro da renda; com disponível "0.00", MUST explicar que não há renda livre e não permitir confirmar.

#### Scenario: Invitation after saving income
- **GIVEN** uma pessoa sem verbas
- **WHEN** ela salva a renda
- **THEN** vê o convite e pode recusá-lo

#### Scenario: No invitation for who already has envelopes
- **WHEN** quem tem verbas salva a renda
- **THEN** nenhum convite aparece

### Requirement: Android previews and edits the split
O Android SHALL oferecer os modelos 60/20/10/10 (Gastos fixos `FIXED` 60; Investimento `GOAL` com alocação de patrimônio 20; Reserva de emergência `GOAL` 10; Lazer `LIMIT` 10), 50/30/20 (Necessidades `FIXED` 50; Desejos `LIMIT` 30; Poupança e investimentos `GOAL` com alocação de patrimônio 20) e Montar do zero, permitindo editar, incluir e remover partes. A cada edição MUST mostrar o valor em reais de cada parte, o total alocado e o que falta ou sobra para 100%. O valor de cada parte MUST ser o disponível vezes o percentual, arredondado para baixo no centavo, sem ponto flutuante. Havendo divisão salva, o fluxo MUST abrir com ela. O texto MUST informar que os modelos são pontos de partida educativos, não recomendação financeira.

#### Scenario: Example table
- **GIVEN** disponível "5000.00"
- **WHEN** escolhe 60/20/10/10
- **THEN** vê "3000.00", "1000.00", "500.00" e "500.00" e total "5000.00"

#### Scenario: Rounding never exceeds the income
- **GIVEN** disponível "1000.01" e três partes de 33%, 33% e 34%
- **THEN** os valores são "330.00", "330.00" e "340.00" e sobra "0.01" não alocado

#### Scenario: Above one hundred percent
- **WHEN** as partes somam 110%
- **THEN** a tela mostra 10% a mais e não permite avançar

#### Scenario: Below one hundred percent
- **WHEN** as partes somam 90%
- **THEN** os 10% restantes aparecem como não alocados e é possível avançar

### Requirement: Android reviews the envelopes before creating them
O Android SHALL mostrar, antes de criar, nome, tipo e valor de cada verba, todos editáveis, e permitir quebrar uma parte em várias verbas repartindo o valor dela. Nenhuma verba MUST ser criada antes da confirmação, e a confirmação MUST ficar bloqueada se o total das verbas passar do disponível.

#### Scenario: Fixed expenses split in three
- **GIVEN** a parte "Gastos fixos" de "3000.00"
- **WHEN** a pessoa a quebra em Aluguel "2000.00", Luz "300.00" e Internet "100.00"
- **THEN** vê "600.00" ainda livres nessa parte e pode confirmar

#### Scenario: Going back
- **WHEN** a pessoa volta ou fecha a revisão
- **THEN** nenhuma verba é criada

#### Scenario: Stale available income
- **WHEN** a API responde `BUDGET_SPLIT_STALE`
- **THEN** o Android atualiza o disponível, mantém os percentuais e pede nova revisão

#### Scenario: Narrow screen
- **GIVEN** uma tela de 360 dp de largura
- **THEN** edição e revisão cabem sem rolagem horizontal e os controles têm alvo de toque de 48 dp
