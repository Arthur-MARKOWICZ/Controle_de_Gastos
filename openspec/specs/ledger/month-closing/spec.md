# month closing Specification

## Purpose

Oferece ao titular o fechamento do mês anterior: resumo consumi/apliquei, sinais
distintos de sobra e atraso, estouros, acknowledgement de “já visto” e ações de
aporte pontual ou plano, sem alterar a regra de carry de LIMIT/FIXED.

## Requirements

### Requirement: Closing payload for the previous calendar month
The system SHALL expose an authenticated read of the month-closing for the
previous calendar month in America/Sao_Paulo. The payload MUST include income,
expenses (consumo), applied (apliquei) and netBalance as two-decimal BRL
strings for that closed month, plus pending status for the authenticated owner. In `SEPARATE`
business budget mode, `BUSINESS` envelopes MUST NOT count in these totals.

#### Scenario: Owner requests closing of previous month
- **GIVEN** today is "2026-12-03" in America/Sao_Paulo
- **AND** the owner has history for "2026-11" with expenses "1200.00", applied "300.00" and income "5000.00"
- **WHEN** they request the month-closing for the previous month
- **THEN** the closed month is "2026-11"
- **AND** expenses is "1200.00", applied is "300.00" and income is "5000.00"
- **AND** every monetary amount is a two-decimal string

#### Scenario: First calendar day of a new month
- **GIVEN** today is "2026-12-01" in America/Sao_Paulo
- **WHEN** the owner requests month-closing
- **THEN** the closed month is "2026-11"
- **AND** the response succeeds

#### Scenario: Business expenses in separate mode
- **GIVEN** `SEPARATE` mode with personal expenses "1200.00" and business expenses "400.00" in the closed month
- **WHEN** the owner requests month-closing
- **THEN** expenses is "1200.00"

### Requirement: Distinct surplus signals
The closing payload SHALL list three signal kinds with amounts as two-decimal
strings: UNALLOCATED_INCOME (renda fixa + rendas extras da competência − soma das bases do mês fechado, floored at
"0.00"), LIMIT_UNUSED (base − gastos do mês para cada LIMIT owned, when
positive), and GOAL_UNDERFUNDED (planned contribution shortfall for GOAL in
that month). Signal kind MUST be explicit so clients can style them apart.
The income in the payload summary MUST include the extra income of the closed month. In `SEPARATE` mode, `BUSINESS` envelopes MUST NOT produce signals nor reduce UNALLOCATED_INCOME.

#### Scenario: Unallocated income
- **GIVEN** closed-month income "5000.00" and owned base allocations totaling "4900.00"
- **WHEN** the owner requests month-closing
- **THEN** a signal UNALLOCATED_INCOME with amount "100.00" is present

#### Scenario: Unallocated income includes extra income
- **GIVEN** closed-month fixed income "5000.00", an extra entry "800.00" in that month and owned base allocations totaling "4900.00"
- **WHEN** the owner requests month-closing
- **THEN** a signal UNALLOCATED_INCOME with amount "900.00" is present
- **AND** the summary income is "5800.00"

#### Scenario: Unused LIMIT budget
- **GIVEN** a LIMIT envelope "Lazer" with base "300.00" and expenses "200.00" in the closed month
- **WHEN** the owner requests month-closing
- **THEN** a signal LIMIT_UNUSED for "Lazer" with amount "100.00" is present

#### Scenario: Underfunded GOAL
- **GIVEN** a GOAL envelope "Investimentos" whose planned contribution for the closed month exceeds contributions recorded in that month by "150.00"
- **WHEN** the owner requests month-closing
- **THEN** a signal GOAL_UNDERFUNDED for "Investimentos" with amount "150.00" is present

#### Scenario: Fully spent LIMIT has no unused signal
- **GIVEN** a LIMIT envelope with base "300.00" and expenses "300.00" in the closed month
- **WHEN** the owner requests month-closing
- **THEN** no LIMIT_UNUSED signal exists for that envelope

#### Scenario: Business base in separate mode
- **GIVEN** `SEPARATE` mode, income "5000.00", personal bases "4900.00" and business bases "1000.00"
- **WHEN** the owner requests month-closing
- **THEN** UNALLOCATED_INCOME is "100.00"

### Requirement: Overrun list for the closed month
The closing payload SHALL include each owned LIMIT or FIXED envelope whose
available balance for the closed month is negative, with the negative available
amount as a two-decimal string. GOAL, SAVINGS_TARGET and ANNUAL_EXPENSE MUST
NOT appear in the overrun list solely for negative available.

#### Scenario: LIMIT finished negative
- **GIVEN** LIMIT "Combustível" ended "2026-11" with available "-35.10"
- **WHEN** the owner requests month-closing for "2026-11"
- **THEN** the overrun list includes "Combustível" with amount "-35.10"

#### Scenario: Accumulating purpose excluded from overrun list
- **GIVEN** a GOAL envelope with negative available in the closed month
- **WHEN** the owner requests month-closing
- **THEN** that GOAL is absent from the overrun list

### Requirement: Acknowledgement of closing seen
The system SHALL record that the owner has seen (or dismissed) the closing for
a given YearMonth. While acknowledged, month-closing for that month MUST report
pending=false. Acknowledging without applying actions MUST NOT create ledger
entries or change envelope base amounts.

#### Scenario: Dismiss without mutation
- **GIVEN** an owner with pending closing for "2026-11"
- **WHEN** they acknowledge "2026-11" without contributions or base changes
- **THEN** pending for "2026-11" becomes false
- **AND** no new CONTRIBUTION exists
- **AND** no envelope baseAmount changed

#### Scenario: Already acknowledged
- **GIVEN** the owner already acknowledged "2026-11"
- **WHEN** they request month-closing for "2026-11"
- **THEN** pending is false

### Requirement: One-shot contribution from closing
The owner SHALL be able to register one or more CONTRIBUTION entries dated in
the new calendar month (America/Sao_Paulo) as part of closing actions, only
into envelopes they own that accumulate (GOAL, SAVINGS_TARGET or
ANNUAL_EXPENSE). Amounts MUST be positive two-decimal BRL strings. Completing
the action MUST acknowledge the closed month.

#### Scenario: Contribute spare into a GOAL
- **GIVEN** pending closing for "2026-11" and owned GOAL "Investimentos"
- **AND** today is in "2026-12" in America/Sao_Paulo
- **WHEN** the owner applies a CONTRIBUTION of "100.00" to "Investimentos" from closing
- **THEN** a CONTRIBUTION of "100.00" exists with occurredAt in "2026-12"
- **AND** pending for "2026-11" is false

#### Scenario: LIMIT is not a valid contribution target from closing
- **GIVEN** owned LIMIT "Lazer"
- **WHEN** the owner attempts a closing CONTRIBUTION of "50.00" into "Lazer"
- **THEN** the API rejects the request with 400
- **AND** no CONTRIBUTION is created

### Requirement: Permanent plan change is optional and constrained
When the owner chooses to raise base amounts from closing, the system SHALL
apply changeBaseAmount only on envelopes they own and MUST reject the batch
when the resulting sum of bases would exceed monthly income (soma-base ≤
renda). Completing a valid plan change MUST acknowledge the closed month.

#### Scenario: Raise bases within income
- **GIVEN** income "5000.00", bases summing to "4800.00", and owned GOAL "Investimentos" with base "200.00"
- **WHEN** the owner raises "Investimentos" base to "300.00" from closing
- **THEN** the base becomes "300.00"
- **AND** pending closing is false

#### Scenario: Sum of bases would exceed income
- **GIVEN** income "5000.00" and bases already summing to "5000.00"
- **WHEN** the owner tries to raise any base from closing
- **THEN** the API rejects with 400
- **AND** no baseAmount changes

### Requirement: Authorization — owner only
Month-closing reads and mutations SHALL be available only to the authenticated
envelope owner for their own portfolio. A participant or third party MUST
receive 403 or an empty/not-pending response that does not reveal another
owner's amounts. Responses MUST NOT log monetary detail.

#### Scenario: Participant cannot close owner's month
- **GIVEN** a participant shared on an envelope of another owner
- **WHEN** they request month-closing for that owner's previous month
- **THEN** the API denies access or returns pending=false without that owner's surplus amounts

#### Scenario: Third party
- **GIVEN** a user with no ownership of the portfolio
- **WHEN** they request month-closing for another user's month
- **THEN** they do not receive that owner's closing payload amounts
