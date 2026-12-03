# month closing Specification

## Purpose

Apresenta ao titular na web, em página única, o fechamento do mês anterior na primeira abertura do
mês novo, com sinais coloridos distintos e ações de manter, aportar pontual ou
tornar permanente no plano.

## Requirements

### Requirement: Single-page closing on the web
When month-closing is pending for the owner, the web app SHALL present one
scrollable page with sections in fixed order: (1) closed-month resumo
consumi/apliquei with unallocated income, (2) signals and overruns when any,
(3) decision on surplus inline in the last section. The page MUST be
dismissible via “manter” without forcing a contribution, and MUST NOT require
an extra step or screen to reach the surplus decision.

#### Scenario: Pending closing opens the closing page
- **GIVEN** the owner has pending closing for the previous month
- **WHEN** they complete sign-in and land on the authenticated web shell in the new month
- **THEN** the closing page is shown before or over the main dashboard work
- **AND** sections include resumo, sinais/estouros (if any) and decisão, all on the same page

#### Scenario: Manter dismisses without contribution UI commit
- **GIVEN** the closing page is open
- **WHEN** the owner chooses manter / dispensar
- **THEN** the page closes
- **AND** the client acknowledges the closed month without posting a CONTRIBUTION

### Requirement: Visually distinct surplus markers
The web closing UI SHALL style UNALLOCATED_INCOME with the accent/neutral
highlight token, LIMIT_UNUSED with the success/positive token, and
GOAL_UNDERFUNDED with the danger/negative token. Each row MUST show a visible
label that names the kind in Portuguese (e.g. “Renda não alocada”, “Economia no
limite”, “Meta abaixo do plano”).

#### Scenario: Three kinds rendered with distinct tones
- **GIVEN** the closing payload includes UNALLOCATED_INCOME "100.00", LIMIT_UNUSED "80.00" and GOAL_UNDERFUNDED "150.00"
- **WHEN** the owner views the closing page
- **THEN** each kind has a distinct visual tone matching accent, success and danger respectively
- **AND** each row has a Portuguese label identifying the kind

### Requirement: One-shot contribution is the primary surplus action
In the surplus decision section, the primary action SHALL be registering a pontual
CONTRIBUTION into an owned accumulating envelope. Changing baseAmount MUST be a
secondary control labeled as making the change permanent in the plan.

#### Scenario: Primary CTA is aporte pontual
- **GIVEN** the surplus decision section with UNALLOCATED_INCOME "100.00" and an owned GOAL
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
