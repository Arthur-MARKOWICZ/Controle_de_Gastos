# goal-reset Specification

## Purpose

Permite ao titular reiniciar a contagem acumulada de uma meta de aporte (GOAL), descartando o planejado pendente e voltando a mostrar apenas o valor do mês corrente.

## ADDED Requirements

### Requirement: Owner can reset an accumulating goal
The system SHALL expose an authenticated action to reset a GOAL envelope. The reset MUST store the current calendar month in America/Sao_Paulo as the reset month and MUST NOT delete or alter any ledger entry. From the reset month onward, planned amount, contributed amount and available balance MUST be computed counting months and entries from the first day of the reset month; the base amount is unchanged.

#### Scenario: Reset drops pending accumulation
- **GIVEN** an owned GOAL "Investimentos" with base "100.00" created in "2026-09" and a CONTRIBUTION of "20.00" dated "2026-09-10"
- **AND** today is "2026-10-15" and the summary for "2026-10" shows planned "200.00", contributed "20.00" and remaining "180.00"
- **WHEN** the owner resets "Investimentos"
- **THEN** the summary for "2026-10" shows planned "100.00", contributed "0.00", remaining "100.00" and percent 0
- **AND** the CONTRIBUTION of "20.00" still exists in the entry list

#### Scenario: Accumulation resumes after the reset month
- **GIVEN** the reset above was done on "2026-10-15"
- **WHEN** the owner requests the summary for "2026-11"
- **THEN** planned is "200.00" and contributed is "0.00"

#### Scenario: Contribution already made in the reset month still counts
- **GIVEN** a GOAL with base "100.00", pending accumulation and a CONTRIBUTION of "30.00" dated in the current month
- **WHEN** the owner resets the goal
- **THEN** planned is "100.00", contributed is "30.00" and remaining is "70.00"

#### Scenario: Reset in the creation month
- **GIVEN** a GOAL created in the current month with base "100.00" and no contributions
- **WHEN** the owner resets the goal
- **THEN** planned, contributed and remaining stay "100.00", "0.00" and "100.00" for the current and following months, because accumulation already starts at the creation month

#### Scenario: Months before the reset month keep the previous rule
- **GIVEN** the reset above was done on "2026-10-15"
- **WHEN** the owner requests the summary for "2026-09"
- **THEN** planned is "100.00" and contributed is "20.00"

### Requirement: Reset only clears a positive pending balance
The system MUST reject a reset when the goal has no pending positive amount, that is, when contributed amount is greater than or equal to planned amount, or when the available balance is not positive. The system MUST also reject a reset when the goal was already reset in the current calendar month, since a second reset in the same month would change nothing. The rejection MUST leave the envelope unchanged.

#### Scenario: Nothing pending
- **GIVEN** an owned GOAL with base "100.00" and a CONTRIBUTION of "100.00" in the current month
- **WHEN** the owner resets the goal
- **THEN** the API rejects the request with 409
- **AND** no reset month is stored

#### Scenario: Negative balance is not cleared
- **GIVEN** an owned GOAL whose available balance is "-50.00" because expenses exceed planned plus contributions
- **WHEN** the owner resets the goal
- **THEN** the API rejects the request with 409

#### Scenario: Repeating a reset in the same month
- **GIVEN** a GOAL already reset in the current month
- **WHEN** the owner resets it again, even though planned minus contributed is still positive
- **THEN** the API rejects the request with 409

### Requirement: Only owner resets, only GOAL is eligible
The reset MUST be allowed only to the owner of an active GOAL envelope. Participants and third parties MUST NOT reset it. Envelopes of other purposes, system envelopes and archived envelopes MUST be rejected.

#### Scenario: Participant attempts a reset
- **GIVEN** a user who is participant of a GOAL envelope
- **WHEN** they request the reset
- **THEN** the API rejects the request with 403
- **AND** no reset month is stored

#### Scenario: Third party attempts a reset
- **GIVEN** a user who is neither owner nor participant
- **WHEN** they request the reset
- **THEN** the API responds as for a nonexistent envelope (404)

#### Scenario: Non-GOAL envelope
- **GIVEN** an owned LIMIT, FIXED, SAVINGS_TARGET or ANNUAL_EXPENSE envelope
- **WHEN** the owner requests the reset
- **THEN** the API rejects the request with 400

#### Scenario: System envelope
- **GIVEN** a system envelope owned by the user
- **WHEN** the owner requests the reset
- **THEN** the API rejects the request and stores no reset month

#### Scenario: Archived envelope
- **GIVEN** an archived GOAL
- **WHEN** the owner requests the reset
- **THEN** the API responds as for a nonexistent envelope (404)

### Requirement: Accumulated history honours the reset
The accumulated balance of the history summary MUST use the same reset-aware available balance of each GOAL, so that totals stay consistent with the envelope summary.

#### Scenario: History after reset
- **GIVEN** a GOAL with base "100.00" created in "2026-09", no contributions, reset on "2026-10-15"
- **WHEN** the owner requests the history summary up to "2026-10-31"
- **THEN** that GOAL contributes "100.00" to the accumulated balance instead of "200.00"
