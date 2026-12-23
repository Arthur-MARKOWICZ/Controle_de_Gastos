# investments/savings-positions Specification

## Purpose
Depósitos de poupança do titular, com rendimento creditado no aniversário.

## Requirements

### Requirement: Titular registers savings deposits
A API SHALL permitir ao titular cadastrar, listar e excluir depósitos de poupança com valor (BRL maior que zero, duas casas) e data entre 2012-05-04 e hoje. Só o titular acessa (outro usuário 404, sem autenticação 401); a exportação MUST incluí-los e a exclusão da conta apagá-los.

#### Scenario: Deposit before the current rule is rejected
- **WHEN** o titular envia data 2012-05-03
- **THEN** a API responde 400

#### Scenario: Third party cannot delete
- **WHEN** outro usuário exclui o depósito
- **THEN** a API responde 404

### Requirement: Savings yield is credited on the anniversary
O saldo SHALL creditar, a cada aniversário mensal já alcançado, a taxa da série 195 do BCB do início daquele período, arredondando a duas casas com HALF_EVEN só no final. Depósitos nos dias 29, 30 e 31 MUST ter aniversário no dia 1 do mês seguinte. Período sem taxa conhecida MUST NOT ser creditado.

#### Scenario: Two anniversaries
- **GIVEN** depósito "1000.00" e taxa "0.5000" em dois períodos completos
- **WHEN** o titular lista
- **THEN** o saldo é "1010.02"

#### Scenario: Day before the anniversary
- **GIVEN** depósito em 2026-11-10 e hoje 2026-12-09
- **WHEN** o titular lista
- **THEN** o saldo é igual ao depósito
