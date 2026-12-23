# investments/investment-income Specification

## Purpose
Proventos lançados à mão pelo titular, com imposto e líquido estimados.

## Requirements

### Requirement: Titular records investment income
A API SHALL permitir ao titular cadastrar, listar e excluir proventos com ticker, tipo (`DIVIDEND`, `JCP`, `FII_INCOME`, `AMORTIZATION`), data de pagamento não futura e valor bruto total (BRL maior que zero). Registrar um provento MUST NOT criar receita nem alterar verbas. Só o titular acessa (outro usuário 404, sem autenticação 401); a exportação MUST incluí-los e a exclusão da conta apagá-los; logs MUST NOT registrar tickers com valores.

#### Scenario: Income does not touch the budget
- **WHEN** o titular registra um dividendo
- **THEN** nenhuma receita ou lançamento é criado

#### Scenario: Third party cannot delete
- **WHEN** outro usuário exclui o provento
- **THEN** a API responde 404

### Requirement: Net income follows the tax rule of its type
Com acesso premium, cada provento SHALL trazer imposto e líquido estimados: JCP com 15% até 2025-12-31 e 17,5% a partir de 2026-01-01; dividendo isento quando a soma do mês da mesma empresa (quatro primeiras letras do ticker) for até "50000.00" e, acima disso, 10% sobre o total, para pagamentos a partir de 2026-01-01; `FII_INCOME` isento; `AMORTIZATION` sem imposto calculado. Sem acesso premium, imposto e líquido MUST ser nulos.

#### Scenario: JCP in 2026
- **WHEN** um JCP de "100.00" é pago em 2026-01-01
- **THEN** o imposto é "17.50" e o líquido "82.50"

#### Scenario: JCP in 2025
- **WHEN** um JCP de "100.00" é pago em 2025-12-31
- **THEN** o imposto é "15.00"

#### Scenario: Dividend threshold
- **WHEN** a empresa paga "50000.00" num mês
- **THEN** o imposto é "0.00"
- **AND** com "60000.00" o imposto é "6000.00"

#### Scenario: Premium denied
- **GIVEN** um titular sem acesso premium
- **WHEN** lista os proventos
- **THEN** imposto e líquido vêm nulos
