# Spec Delta

## MODIFIED Requirements

### Requirement: Folha única de lançamento
O aplicativo Android SHALL abrir o registro de gasto ou aporte numa única folha inferior que reúne verba, valor, data e descrição opcional, sem exigir um diálogo só para escolher a verba. A escolha "Sem categoria" MUST estar sempre disponível para gasto.

#### Scenario: Lançamento a partir do atalho global
- **GIVEN** a pessoa autenticada está na Visão geral, em Verbas, em Gastos anuais ou na aba Gastos
- **AND** existe ao menos uma verba em que ela pode registrar gasto
- **WHEN** ela aciona "Novo gasto"
- **THEN** uma folha inferior apresenta a escolha da verba junto dos campos de valor, data e descrição
- **AND** confirmar envia um único lançamento `EXPENSE` com o valor em string decimal de duas casas

#### Scenario: Sem verba de gasto
- **GIVEN** o mês exibido não tem verba de limite, compromisso fixo nem gasto anual
- **WHEN** a pessoa aciona "Novo gasto"
- **THEN** a folha abre com "Sem categoria" selecionada
- **AND** confirmar registra o gasto nela, sem exigir criar outra verba

#### Scenario: Gasto sem categoria com outras verbas existentes
- **GIVEN** a pessoa tem verbas de gasto
- **WHEN** ela escolhe "Sem categoria" na folha e confirma
- **THEN** o app obtém a verba "Sem categoria" (criada se ainda não existir) e envia um único lançamento `EXPENSE` nela
- **AND** a prévia de saldo previsto não é exibida para essa escolha

#### Scenario: Aporte pelo card da meta
- **GIVEN** a pessoa é proprietária de uma verba de meta de aporte ou de acumulação
- **WHEN** ela aciona a ação primária dessa verba
- **THEN** a folha abre já naquela verba, com tipo `CONTRIBUTION`
- **AND** um participante da mesma verba vê ação primária de gasto, não de aporte
