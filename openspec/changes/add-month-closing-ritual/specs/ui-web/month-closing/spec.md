# Spec Delta

## Purpose

Guia o titular na web pelo fechamento do mês anterior na primeira abertura do
mês novo, com sinais coloridos distintos e ações de manter, aportar pontual ou
tornar permanente no plano.

## ADDED Requirements

### Requirement: Guided closing steps on the web
When month-closing is pending for the owner, the web app SHALL present a guided
flow with: (1) closed-month resumo consumi/apliquei, (2) overrun list when any,
(3) decision on surplus. The flow MUST be dismissible via “manter” without
forcing a contribution.

#### Scenario: Pending closing opens the wizard
- **GIVEN** the owner has pending closing for the previous month
- **WHEN** they complete sign-in and land on the authenticated web shell in the new month
- **THEN** the closing wizard is shown before or over the main dashboard work
- **AND** steps include resumo, estouros (if any) and decisão

#### Scenario: Manter dismisses without contribution UI commit
- **GIVEN** the closing wizard is open
- **WHEN** the owner chooses manter / dispensar
- **THEN** the wizard closes
- **AND** the client acknowledges the closed month without posting a CONTRIBUTION

### Requirement: Visually distinct surplus markers
The web closing UI SHALL style UNALLOCATED_INCOME with the accent/neutral
highlight token, LIMIT_UNUSED with the success/positive token, and
GOAL_UNDERFUNDED with the danger/negative token. Each row MUST show a visible
label that names the kind in Portuguese (e.g. “Renda não alocada”, “Economia no
limite”, “Meta abaixo do plano”).

#### Scenario: Three kinds rendered with distinct tones
- **GIVEN** the closing payload includes UNALLOCATED_INCOME "100.00", LIMIT_UNUSED "80.00" and GOAL_UNDERFUNDED "150.00"
- **WHEN** the owner views the surplus step
- **THEN** each kind has a distinct visual tone matching accent, success and danger respectively
- **AND** each row has a Portuguese label identifying the kind

### Requirement: One-shot contribution is the primary surplus action
On the surplus step, the primary action SHALL be registering a pontual
CONTRIBUTION into an owned accumulating envelope. Changing baseAmount MUST be a
secondary control labeled as making the change permanent in the plan.

#### Scenario: Primary CTA is aporte pontual
- **GIVEN** the surplus step with UNALLOCATED_INCOME "100.00" and an owned GOAL
- **WHEN** the owner views available actions
- **THEN** the primary control starts a one-shot contribution flow
- **AND** a secondary control offers tornar permanente no plano

### Requirement: LIMIT unused suggests contribution without implying carry
When a LIMIT_UNUSED signal is shown, the UI MAY offer “transformar em aporte”
into a GOAL. Copy MUST NOT state that the unused LIMIT balance is stored or
carried into the next month.

#### Scenario: Transform economy into contribution
- **GIVEN** LIMIT_UNUSED "100.00" for "Lazer" and owned GOAL "Investimentos"
- **WHEN** the owner chooses transformar em aporte of "100.00" into "Investimentos"
- **THEN** the client posts the closing contribution of "100.00"
- **AND** on-screen copy does not claim that LIMIT carries unused balance
