# savings-deadline Specification

## Purpose

Prazo opcional da meta de acumulação e aporte mensal necessário para alcançá-la.

## Requirements

### Requirement: Savings target accepts an optional deadline month
A meta de acumulação (`SAVINGS_TARGET`) SHALL aceitar um prazo opcional `targetMonth` (`YYYY-MM`), definido ou removido somente pelo proprietário. Um prazo novo ou alterado MUST ser o mês corrente (America/Sao_Paulo) ou posterior. Outros propósitos MUST rejeitar o campo. Metas sem prazo continuam como hoje.

#### Scenario: Owner sets a deadline
- **GIVEN** hoje é "2026-12-22" e a meta "Viagem" do proprietário tem alvo "6000.00"
- **WHEN** ele define `targetMonth` "2027-05"
- **THEN** a meta passa a informar o prazo "2027-05"

#### Scenario: Past deadline is rejected
- **WHEN** o proprietário define `targetMonth` "2026-11" em dezembro de 2026
- **THEN** a API responde 400 e o prazo não muda

#### Scenario: Deadline on another purpose
- **WHEN** o proprietário envia `targetMonth` para uma verba `LIMIT`
- **THEN** a API responde 400

#### Scenario: Owner removes the deadline
- **GIVEN** uma meta com prazo
- **WHEN** o proprietário envia `targetMonth` vazio
- **THEN** a meta fica sem prazo e sem aporte necessário

#### Scenario: Participant and third party
- **WHEN** um participante tenta alterar o prazo
- **THEN** a API responde 403
- **WHEN** um terceiro tenta alterar o prazo
- **THEN** a API responde 404

### Requirement: Required monthly contribution is derived by the backend
Para meta com prazo, a API SHALL devolver `deadline` com `targetMonth`, `status` (`OPEN`, `REACHED`, `OVERDUE`), `monthsLeft` e `monthlyRequired`. `monthlyRequired` MUST ser (alvo − disponível) dividido pelos meses do mês corrente até o prazo, inclusive, arredondado para cima no centavo. Alvo atingido devolve `REACHED` e "0.00"; prazo passado sem atingir devolve `OVERDUE` com `monthsLeft` 0 e `monthlyRequired` nulo.

#### Scenario: Monthly amount rounds up
- **GIVEN** hoje é "2026-12-22", alvo "1000.00", disponível "0.00" e prazo "2027-02"
- **WHEN** o proprietário consulta a meta
- **THEN** `monthsLeft` é 3 e `monthlyRequired` é "333.34"

#### Scenario: Deadline in the current month
- **GIVEN** alvo "500.00", disponível "200.00" e prazo no mês corrente
- **THEN** `monthsLeft` é 1 e `monthlyRequired` é "300.00"

#### Scenario: Target already reached
- **GIVEN** alvo "500.00" e disponível "500.00"
- **THEN** `status` é `REACHED` e `monthlyRequired` é "0.00"

#### Scenario: Overdue
- **GIVEN** prazo "2027-02", alvo não atingido e hoje em "2027-03"
- **THEN** `status` é `OVERDUE` e `monthlyRequired` é nulo

### Requirement: Deadline visibility follows balance visibility
Quem pode ver o saldo da verba SHALL ver `deadline`; o participante `DEPENDENT`, que não vê saldo nem alvo (ADR-0041), MUST NOT recebê-lo.

#### Scenario: Participant reads and third party does not
- **WHEN** um participante consulta a meta compartilhada
- **THEN** recebe o mesmo `deadline` do proprietário
- **WHEN** um terceiro consulta
- **THEN** a API responde 404

#### Scenario: Dependent does not receive the deadline
- **GIVEN** um participante com perfil `DEPENDENT` em uma meta com prazo
- **WHEN** ele consulta as verbas ou o resumo do mês
- **THEN** a meta vem sem `deadline`

### Requirement: Deadline follows titular rights
A exportação do titular SHALL incluir o prazo, e a exclusão da conta MUST removê-lo com a verba.

#### Scenario: Export
- **GIVEN** uma meta com prazo "2027-05"
- **WHEN** o titular exporta seus dados
- **THEN** o arquivo contém "2027-05"
