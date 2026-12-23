# investments/wealth-evolution Specification

## Purpose
Histórico mensal da carteira do titular a partir da implantação.

## Requirements

### Requirement: Monthly portfolio history
O sistema SHALL guardar, por titular e mês, o custo e o valor bruto atual por classe (renda fixa, Tesouro, poupança, ações, FIIs) e `complete`. A última gravação do mês vale. Não há dados anteriores à implantação e o sistema MUST NOT estimá-los.

#### Scenario: Same month is updated
- **WHEN** a rotina roda duas vezes no mesmo mês
- **THEN** há um só registro, com os valores da segunda

#### Scenario: Missing price
- **GIVEN** uma ação sem cotação
- **THEN** o mês é gravado com `complete` false

### Requirement: Titular reads the history
`GET /api/v1/investments/evolution` SHALL devolver os meses do titular em ordem crescente. Sem autenticação 401; sem acesso premium 403 `PREMIUM_REQUIRED`. A exportação MUST incluir o histórico e a exclusão da conta apagá-lo.

#### Scenario: Only own history
- **WHEN** o usuário B consulta
- **THEN** não recebe os meses do titular A
