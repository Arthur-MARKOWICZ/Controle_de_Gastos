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

### Requirement: Income over the last twelve months
`GET /api/v1/investments/incomes/summary` SHALL trazer, dos proventos brutos pagos nos 12 meses até hoje, o total geral, por ticker e por mês. Só o titular acessa (sem autenticação 401) e o acesso é gratuito.

#### Scenario: Old income is out
- **GIVEN** proventos de "10.00" há 2 meses e "50.00" há 13 meses
- **WHEN** o titular consulta
- **THEN** o total é "10.00"

### Requirement: Yield received by the titular
Cada ticker do resumo de proventos SHALL trazer `yieldOnCost` (proventos 12m ÷ custo da posição) e `yieldOnValue` (÷ valor atual), em percentual, sem contar amortizações. Custo zero ou valor ausente MUST dar null. O contrato MUST descrevê-los como proventos recebidos pelo titular, não DY de mercado.

#### Scenario: Zero cost
- **GIVEN** um ticker totalmente vendido com provento recente
- **WHEN** o titular consulta
- **THEN** os dois yields são null

### Requirement: Twelve month estimate
A resposta SHALL trazer a estimativa dos próximos 12 meses, igual à média mensal dos últimos 12 vezes 12, sem amortizações, sempre com `estimate` verdadeiro.

#### Scenario: Estimate flagged
- **GIVEN** "120.00" recebidos nos últimos 12 meses
- **WHEN** o titular consulta
- **THEN** a estimativa é "120.00" marcada como estimativa
