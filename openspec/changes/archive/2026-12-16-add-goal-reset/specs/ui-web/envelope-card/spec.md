## ADDED Requirements

### Requirement: Owner can reset a goal from the card
The web card of a GOAL envelope SHALL show "Reiniciar meta" as a secondary action only to the owner, only when there is a pending positive amount and only when the goal was not already reset in the current month. Activating it MUST ask for confirmation stating that the pending amount will be discarded and that past entries are kept. After success, the card MUST show the refreshed planned, contributed and remaining amounts and announce the result to assistive technology.

#### Scenario: Owner with pending amount
- **GIVEN** an owner viewing a GOAL with planned "200.00", contributed "20.00" and remaining "180.00"
- **WHEN** the card renders
- **THEN** "Reiniciar meta" is available as a secondary action and the primary action remains registering a contribution

#### Scenario: Confirm resets the goal
- **GIVEN** the confirmation dialog of "Reiniciar meta" is open
- **WHEN** the owner confirms
- **THEN** the card shows planned "100.00", contributed "0.00" and remaining "100.00"

#### Scenario: No pending amount or not owner
- **GIVEN** a GOAL whose remaining is "0.00", or a participant viewing the card
- **WHEN** the card renders
- **THEN** "Reiniciar meta" is not shown

### Requirement: Glossary explains accumulating goals and reset
The web glossary SHALL describe the GOAL ("Meta de aporte") as a goal whose planned amount accumulates month by month until contributions cover it, and SHALL include a "Reiniciar meta" term explaining that it discards the pending amount, counts again from the current month and keeps past entries.

#### Scenario: Glossary lists the terms
- **WHEN** the user opens the glossary
- **THEN** "Meta de aporte" states that planned accumulates monthly
- **AND** "Reiniciar meta" is listed with its explanation
