## ADDED Requirements

### Requirement: Owner can reset a goal from the Android card
The Android envelope card of a GOAL SHALL offer "Reiniciar meta" as a secondary action only to the owner, only when there is a pending positive amount and only when the goal was not already reset in the current month. It MUST require confirmation that states the pending amount is discarded and past entries are kept, and MUST refresh the card amounts after success.

#### Scenario: Owner confirms reset
- **GIVEN** an owner viewing a GOAL with planned "200.00", contributed "20.00"
- **WHEN** they choose "Reiniciar meta" and confirm
- **THEN** the card shows planned "100.00", contributed "0.00" and remaining "100.00"

#### Scenario: Participant or nothing pending
- **GIVEN** a participant, or a GOAL with remaining "0.00"
- **WHEN** the card renders
- **THEN** "Reiniciar meta" is not shown

#### Scenario: Server rejects the reset
- **GIVEN** the API answers 409
- **WHEN** the owner confirms the reset
- **THEN** the card keeps its amounts and shows a message that there is nothing pending to reset
