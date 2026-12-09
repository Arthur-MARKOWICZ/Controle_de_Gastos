# desktop extra income Specification

## Purpose

Permite registrar, listar e remover rendas extras do mês no cliente desktop.

## ADDED Requirements

### Requirement: Manage extra income in the client
The desktop client SHALL let the owner register an extra income (amount, description, date), list the entries of the selected month with their total, and remove an entry after confirmation. After a change, the month summary MUST reflect the new unallocated amount.

#### Scenario: Register
- **WHEN** the owner submits amount "5000.00", description "13º salário" and date "2026-12-20"
- **THEN** the entry appears in the month list and the unallocated amount increases by "5000.00"

#### Scenario: Remove
- **WHEN** the owner confirms removal of an entry
- **THEN** it leaves the list and the unallocated amount decreases by its amount

#### Scenario: Validation and failure
- **WHEN** the amount is empty, zero or the description is blank
- **THEN** the form shows an error in Portuguese and sends nothing
- **AND** a failed request keeps the form data and shows a retry message

#### Scenario: Empty month
- **WHEN** the month has no extra income
- **THEN** the list shows an empty state with the register action
