# month closing Specification

## Purpose

Mostra ao titular no Android, em lista rolável única, o mesmo ritual de fechamento do mês anterior na
primeira abertura do mês novo, com os três sinais distintos e as mesmas ações
de manter, aporte pontual ou plano permanente.

## Requirements

### Requirement: Guided closing on first open of the new month
When month-closing is pending, the Android app SHALL show a single scrollable
closing screen after authentication on the first open in the new calendar month
(America/Sao_Paulo). The screen MUST cover resumo, sinais/estouros when present, and
surplus decision inline in the last section (no extra step), and MUST allow
dismiss via manter.

#### Scenario: Pending closing after sign-in
- **GIVEN** the owner has pending closing for the previous month
- **WHEN** they open the Android app already (or newly) authenticated in the new month
- **THEN** the closing screen appears
- **AND** choosing manter acknowledges without creating a CONTRIBUTION

#### Scenario: Already acknowledged this month
- **GIVEN** the owner already acknowledged the previous month's closing
- **WHEN** they open the Android app again in the same new month
- **THEN** the closing screen does not appear again

### Requirement: Distinct surplus markers on Android
The Android closing UI SHALL present UNALLOCATED_INCOME, LIMIT_UNUSED and
GOAL_UNDERFUNDED with distinct tones (accent/neutral, success/positive,
danger/negative) and Portuguese labels for each kind.

#### Scenario: Markers readable without color alone
- **GIVEN** all three signal kinds in the payload
- **WHEN** the owner views the closing screen
- **THEN** each kind has a Portuguese text label
- **AND** each kind uses a distinct tone consistent with the web ritual

### Requirement: Primary action is one-shot contribution
The primary surplus action on Android SHALL be a pontual CONTRIBUTION into an
owned accumulating envelope. Permanent baseAmount change MUST be secondary.
LIMIT_UNUSED MAY offer transformar em aporte without claiming LIMIT carry.

#### Scenario: Contribute from surplus
- **GIVEN** UNALLOCATED_INCOME "100.00" and owned GOAL "Investimentos"
- **WHEN** the owner completes an aporte pontual of "100.00"
- **THEN** the app requests the closing contribution
- **AND** the screen closes after success
