# reporting/period-summary Specification

## Purpose

Entregar em um arquivo a visão mensal ou anual do orçamento, comparando cada mês com o anterior.

## Requirements

### Requirement: Relatório por período
O sistema SHALL gerar um relatório para um intervalo de meses completos, de 1 a 12 meses, com uma linha por mês contendo renda mensal informada, renda extra, gastos, aportes e valor aplicado em verbas de patrimônio.

#### Scenario: Relatório anual
- **GIVEN** um usuário com renda `5000.00` e gastos `1200.50` em março de 2026
- **WHEN** ele pede o período de 2026-01-01 a 2026-12-31
- **THEN** o arquivo tem 12 linhas e a de março mostra renda `5000.00` e gastos `1200.50`

#### Scenario: Intervalo inválido
- **WHEN** o intervalo não cobre meses completos ou passa de 12 meses
- **THEN** o sistema responde 400 sem gerar arquivo

#### Scenario: Verba de patrimônio
- **GIVEN** um gasto de `300.00` em verba marcada como alocação de patrimônio
- **WHEN** o relatório do mês é gerado
- **THEN** o valor aparece como aplicado e não soma nos gastos

### Requirement: Comparativo entre meses
O relatório SHALL mostrar, para cada mês, a diferença de gastos em relação ao mês anterior, no total e por verba. O primeiro mês do intervalo MUST ser comparado com o mês imediatamente anterior ao intervalo.

#### Scenario: Relatório de um mês
- **GIVEN** gastos de `1000.00` em fevereiro e `1200.50` em março
- **WHEN** o usuário pede só março
- **THEN** a diferença mostrada é `200.50`

#### Scenario: Mês anterior sem gastos
- **WHEN** o mês anterior não tem gastos
- **THEN** a diferença é o valor total do mês

### Requirement: Detalhe por verba limitado ao acesso
O relatório SHALL detalhar gastos e aportes por mês e verba usando apenas as verbas que o usuário pode ver, e MUST informar no arquivo que verbas compartilhadas incluem lançamentos de outros participantes.

#### Scenario: Proprietário e participante
- **WHEN** o proprietário ou um participante de uma verba compartilhada gera o relatório
- **THEN** a verba aparece com os totais, sem identificar quem lançou

#### Scenario: Terceiro
- **WHEN** um usuário sem relação com a verba gera o relatório
- **THEN** nem o nome nem os valores dela aparecem

#### Scenario: Dependente
- **WHEN** um participante com perfil dependente gera o relatório
- **THEN** a verba em que ele é dependente não aparece
