# Spec Delta

## MODIFIED Requirements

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
