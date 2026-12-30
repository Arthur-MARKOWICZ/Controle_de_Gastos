## ADDED Requirements

### Requirement: Cópia inclui a divisão de renda salva
A exportação SHALL incluir o modelo, as partes e os percentuais da divisão salva do titular, e somente a dele.

#### Scenario: Titular com divisão salva
- **WHEN** ele exporta
- **THEN** a cópia traz o modelo e cada parte com nome, tipo e percentual

#### Scenario: Terceiro
- **WHEN** outra pessoa exporta
- **THEN** a divisão do titular não aparece
