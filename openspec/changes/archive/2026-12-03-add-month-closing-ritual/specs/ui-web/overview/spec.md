# Spec Delta

## ADDED Requirements

### Requirement: Overview triggers pending month closing
When the authenticated owner has pending month-closing for the previous
calendar month, Visão geral SHALL start or surface the month-closing flow
before treating the month as fully settled. A participant MUST NOT be shown
the owner's closing ritual. After acknowledgement, Visão geral MUST NOT reopen
the ritual for that closed month.

#### Scenario: Owner with pending closing
- **GIVEN** an owner with pending closing for the previous month
- **WHEN** they open Visão geral in the new month
- **THEN** the month-closing flow is presented

#### Scenario: Participant on overview
- **GIVEN** a participant with shared envelopes and no owned portfolio income
- **WHEN** they open Visão geral
- **THEN** the owner's month-closing ritual is not shown

#### Scenario: After acknowledgement
- **GIVEN** the owner already acknowledged the previous month
- **WHEN** they open Visão geral again
- **THEN** the month-closing flow does not reopen for that month
