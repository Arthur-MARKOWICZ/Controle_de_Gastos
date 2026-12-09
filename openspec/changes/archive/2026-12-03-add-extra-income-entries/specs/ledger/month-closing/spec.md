## MODIFIED Requirements

### Requirement: Distinct surplus signals
The closing payload SHALL list three signal kinds with amounts as two-decimal
strings: UNALLOCATED_INCOME (renda fixa + rendas extras da competência − soma das bases do mês fechado, floored at
"0.00"), LIMIT_UNUSED (base − gastos do mês para cada LIMIT owned, when
positive), and GOAL_UNDERFUNDED (planned contribution shortfall for GOAL in
that month). Signal kind MUST be explicit so clients can style them apart.
The income in the payload summary MUST include the extra income of the closed month.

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
