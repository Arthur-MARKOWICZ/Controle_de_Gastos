# ledger/bill-calendar Specification

## Purpose
Apresenta as contas a pagar de um mês, com vencimento e situação, a partir das recorrências de despesa e dos gastos anuais da pessoa.

## Requirements

### Requirement: Contas de um mês
A API SHALL devolver, para um mês `AAAA-MM`, as contas das verbas próprias não arquivadas em ordem de vencimento: recorrências `EXPENSE` e gastos anuais que vencem no mês, cada uma com data, título, verba, valor decimal e situação `PAID`, `PENDING`, `SKIPPED` ou `SCHEDULED`.

#### Scenario: Mês com pendente, paga e prevista
- **GIVEN** uma ocorrência confirmada, uma pendente e uma recorrência ainda por vencer no mês
- **WHEN** a pessoa consulta o calendário do mês atual
- **THEN** elas aparecem como `PAID`, `PENDING` e `SCHEDULED`

#### Scenario: Pagamento excluído
- **GIVEN** uma ocorrência confirmada cujo lançamento foi depois excluído
- **WHEN** a pessoa consulta o calendário do mês
- **THEN** a conta aparece como `SKIPPED`, com o valor sugerido, e não entra na comparação de reajuste
- **AND** se a recorrência também foi excluída, a conta não aparece

#### Scenario: Mês futuro
- **GIVEN** uma recorrência ativa no dia 31 e um gasto anual com vencimento em fevereiro
- **WHEN** a pessoa consulta 2027-02
- **THEN** as duas aparecem como `SCHEDULED`, a recorrência em 2027-02-28

#### Scenario: Pausada ou ainda não iniciada
- **GIVEN** uma recorrência pausada, ou cujo primeiro mês é posterior ao consultado
- **WHEN** não há ocorrência gerada no mês consultado
- **THEN** ela não aparece

#### Scenario: Mês inválido
- **WHEN** o mês é informado como "2027-13"
- **THEN** a API responde 400

### Requirement: Calendário só do proprietário
O calendário MUST conter apenas contas das verbas de que a pessoa é proprietária.

#### Scenario: Participante e terceiro
- **GIVEN** A tem uma conta a vencer em uma verba compartilhada com B
- **WHEN** B, ou um terceiro, consulta o calendário
- **THEN** a conta de A não aparece
