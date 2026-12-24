# investments/portfolio-returns Specification

## Purpose
Informa quanto as ações, os FIIs e os Fiagros do titular renderam por mês e no ano, ao lado do CDI do mesmo período.

## Requirements

### Requirement: Monthly modified Dietz return
`GET /api/v1/investments/returns` SHALL devolver, para cada mês encerrado, `(V1 − V0 − compras + vendas + proventos) ÷ (V0 + fluxos ponderados)`, em percentual com duas casas. V0 e V1 são os valores de ações, FIIs e Fiagros dos snapshots do mês anterior e do mês. Só compras e vendas entram no peso, (dias do mês − dia) ÷ dias do mês; proventos não. Renda fixa, Tesouro e poupança ficam fora.

#### Scenario: Month with a purchase and income
- **GIVEN** abril, V0 "1000.00", compra de "500.00" no dia 15, provento de "20.00" e V1 "1600.00"
- **WHEN** o titular consulta o rendimento
- **THEN** o retorno de abril é "9.60"

### Requirement: Return is omitted when data is not reliable
O retorno do mês MUST ser null, com o motivo, quando: faltar um dos snapshots ou ele estiver incompleto; o denominador não for positivo; ou alguma compra ou venda não estiver refletida numa das fotos: data até o fim do mês registrada depois da foto do mês, ou data até o fim do mês anterior registrada depois da foto dele. Foto sem hora gravada usa o fim do mês dela: compra ou venda com data até ele registrada depois dele. O mês corrente MUST NOT aparecer.

#### Scenario: Missing snapshot
- **GIVEN** não há snapshot de março
- **WHEN** o titular consulta abril
- **THEN** abril vem null com motivo `MISSING_SNAPSHOT`

#### Scenario: Purchase after the last photo of the month
- **GIVEN** a foto de abril foi tirada em 30/04 às 09h00
- **WHEN** o titular registra às 12h00 uma compra datada de 30/04
- **THEN** abril vem null com motivo `RETROACTIVE_ENTRY`

#### Scenario: Retroactive registration
- **GIVEN** em maio o titular registra uma compra datada de março
- **WHEN** consulta o rendimento
- **THEN** março e abril vêm null com motivo `RETROACTIVE_ENTRY`

### Requirement: Year to date return
Cada ano SHALL trazer os retornos mensais disponíveis encadeados, `Π(1+r) − 1`, com `fromMonth` e `toMonth`. Havendo mês sem retorno depois do primeiro disponível no ano, o anual MUST ser null.

#### Scenario: Gap in the year
- **GIVEN** retorno em fevereiro e abril, mas não em março
- **WHEN** o titular consulta
- **THEN** o retorno do ano é null

### Requirement: CDI for the same period
Cada retorno SHALL vir com o CDI acumulado no mesmo período; sem série que o cubra, `cdi` MUST ser null. O acesso exige autenticação (401), é gratuito e reflete só o titular.

#### Scenario: CDI alongside
- **GIVEN** a série do CDI cobre abril
- **WHEN** o titular consulta
- **THEN** abril traz o retorno e o CDI de abril
