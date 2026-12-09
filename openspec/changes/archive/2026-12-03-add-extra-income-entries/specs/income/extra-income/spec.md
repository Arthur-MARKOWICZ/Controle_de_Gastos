# extra income Specification

## Purpose

Permite ao titular registrar rendas avulsas (13º, férias, PLR, restituição de IR, freela) por competência, somadas ao dinheiro não alocado do mês sem alterar a renda fixa nem a regra de soma-base.

## ADDED Requirements

### Requirement: Register an extra income entry
The system SHALL let the authenticated owner register an extra income entry with a positive amount (two-decimal BRL string), a non-blank description (up to 120 characters) and a date. The competence MUST be the month of the date in America/Sao_Paulo.

#### Scenario: Register a 13th salary
- **WHEN** the owner registers amount "5000.00", description "13º salário" and date "2026-12-20"
- **THEN** the entry is created with competence "2026-12"
- **AND** the amount is returned as "5000.00"

#### Scenario: Invalid amount
- **WHEN** the owner registers amount "0.00" or a negative amount
- **THEN** the request is rejected as invalid

#### Scenario: Blank description
- **WHEN** the owner registers an entry with a blank description
- **THEN** the request is rejected as invalid

### Requirement: List extra income entries by month
The system SHALL list the active entries of the owner for a competence month, newest date first, with a total as a two-decimal string. The month defaults to the current month in America/Sao_Paulo.

#### Scenario: List the month
- **GIVEN** active entries "5000.00" and "800.00" in "2026-12" and one "300.00" in "2026-11"
- **WHEN** the owner lists "2026-12"
- **THEN** two entries are returned and the total is "5800.00"

### Requirement: Remove an extra income entry
The system SHALL let the owner remove an entry logically. A removed entry MUST NOT appear in listings or in any sum.

#### Scenario: Remove
- **WHEN** the owner removes an entry
- **THEN** it no longer appears in the listing and the unallocated amount of its month drops by its amount

#### Scenario: Remove an entry that does not exist or is already removed
- **WHEN** the owner removes an unknown or already removed entry
- **THEN** the system responds not found

### Requirement: Extra income does not carry forward
An extra income entry SHALL count only in its own competence month and MUST NOT affect other months or the fixed monthly income.

#### Scenario: Next month unaffected
- **GIVEN** an entry "5000.00" in "2026-12"
- **WHEN** the owner reads the summary of "2027-01"
- **THEN** the unallocated amount does not include "5000.00"

### Requirement: Extra income adds to unallocated money
The month summary SHALL compute unallocated as fixed income plus the month's extra income minus allocated, floored at "0.00". The history summary income MUST include the extra income of the months in the range. The sum-of-bases rule MUST keep comparing only against the fixed income.

#### Scenario: Summary with extra income
- **GIVEN** fixed income "5000.00", allocated "4900.00" and an extra entry "800.00" in the month
- **WHEN** the owner reads the summary of that month
- **THEN** unallocated is "900.00"

#### Scenario: Extra income does not raise the base cap
- **GIVEN** fixed income "5000.00" and an extra entry "800.00"
- **WHEN** the owner creates a base allocation that makes the sum of bases "5100.00"
- **THEN** the request is rejected as above the fixed income

#### Scenario: History includes extra income
- **GIVEN** fixed income "5000.00" and an extra entry "800.00" in the range
- **WHEN** the owner reads the history summary
- **THEN** income is "5800.00"

### Requirement: Authorization of extra income
Only the owner SHALL read, register or remove their extra income entries. Participants of shared envelopes and third parties MUST NOT see or change them.

#### Scenario: Third party
- **WHEN** another user lists or removes the owner's entry
- **THEN** the listing is empty and the removal responds not found

#### Scenario: Unauthenticated
- **WHEN** a request has no valid session
- **THEN** it is rejected as unauthenticated
