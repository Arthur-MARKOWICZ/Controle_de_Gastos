# cdi-rates Specification

## Purpose

Mantém a série do CDI como períodos de taxa diária constante, o calendário de
dias úteis e a atualização diária pelo BCB, para estimar CDBs indexados ao CDI
sem depender de consulta externa a cada leitura.

## Requirements

### Requirement: CDI is stored as periods of constant daily rate
O sistema MUST guardar o CDI como períodos, cada um com data de início e CDI
diário em percentual com seis casas (como publicado pelo BCB, ex.: "0.050788").
Um período vale do seu início até o dia anterior ao início do próximo; o último
vale até hoje. A série inicial MUST cobrir de 2023-01-01 até a data da
implantação, sem lacunas.

#### Scenario: Day inside a period uses that period's rate
- **GIVEN** períodos com início em 2026-06-18 ("0.052531") e 2026-08-06 ("0.051660")
- **WHEN** o sistema consulta o CDI de 2026-07-15
- **THEN** o valor é "0.052531"

#### Scenario: Change takes effect on the period start date
- **GIVEN** períodos com início em 2026-06-18 ("0.052531") e 2026-08-06 ("0.051660")
- **WHEN** o sistema consulta o CDI de 2026-08-05 e de 2026-08-06
- **THEN** os valores são "0.052531" e "0.051660"

#### Scenario: Latest period continues until a new one exists
- **GIVEN** o último período com início em 2026-09-17 ("0.050788") e nenhum período posterior
- **WHEN** o sistema consulta o CDI de 2026-12-30
- **THEN** o valor é "0.050788"

### Requirement: Business days follow the national holiday calendar
Um dia MUST ser útil se for de segunda a sexta e não for feriado nacional.
Os feriados são 01/01, 21/04, 01/05, 07/09, 12/10, 02/11, 15/11, 25/12, a
segunda e a terça de Carnaval, a Sexta-feira Santa, o Corpus Christi e, desde
2024, 20/11. O calendário MUST ser calculado sem consulta externa.

#### Scenario: Movable holidays are not business days
- **WHEN** o sistema classifica 2026-02-16, 2026-02-17, 2026-04-03 e 2026-06-04
- **THEN** nenhum deles é dia útil

#### Scenario: Black Awareness Day counts only from 2024
- **WHEN** o sistema classifica 2023-11-20 e 2024-11-20
- **THEN** 2023-11-20 é dia útil e 2024-11-20 não é

#### Scenario: Calendar matches the published CDI series
- **GIVEN** a série diária do CDI publicada pelo BCB de 2023-01-02 a 2026-12-16
- **WHEN** o sistema lista os dias úteis do mesmo intervalo
- **THEN** a lista é idêntica aos dias da série publicada

### Requirement: CDI accrues on business days from start to the day before the end
O rendimento do dia útil D MUST usar o CDI de D e valer de D até o dia útil
seguinte. Para um intervalo `[início, fim)`, só entram os dias úteis com
`início ≤ D < fim`. O dia do fim MUST NOT render.

#### Scenario: Start day earns, end day does not
- **GIVEN** início em 2026-09-17 (quinta) e fim em 2026-09-18 (sexta)
- **WHEN** o sistema conta os dias de rendimento
- **THEN** conta 1 dia útil (2026-09-17)

#### Scenario: Weekend and holiday earn nothing by themselves
- **GIVEN** início em 2026-04-02 (quinta) e fim em 2026-04-06 (segunda), com Sexta-feira Santa em 2026-04-03
- **WHEN** o sistema conta os dias de rendimento
- **THEN** conta 1 dia útil (2026-04-02)

### Requirement: Daily refresh inserts a period only when the CDI changes
Todo dia, no fuso America/Sao_Paulo, o sistema MUST consultar no BCB a série
do CDI a partir do início do último período. Se algum dia tiver valor
diferente do último período, MUST inserir um período novo com início no
primeiro dia de cada valor novo. Períodos existentes MUST NOT ser alterados
nem apagados.

#### Scenario: Unchanged CDI inserts nothing
- **GIVEN** o último período com início em 2026-09-17 ("0.050788") e a série do BCB inteira com "0.050788"
- **WHEN** a atualização roda
- **THEN** nenhum período é inserido

#### Scenario: New value creates a period at its first day
- **GIVEN** o último período com início em 2026-09-17 ("0.050788") e a série com "0.050788" até 2026-11-05 e "0.049917" a partir de 2026-11-06
- **WHEN** a atualização roda em 2026-11-06
- **THEN** é inserido um período com início 2026-11-06 e valor "0.049917"

#### Scenario: Missed days do not move the period start
- **GIVEN** a atualização sem rodar de 2026-11-06 a 2026-11-12, e a série com "0.049917" desde 2026-11-06
- **WHEN** a atualização roda em 2026-11-13
- **THEN** o período inserido começa em 2026-11-06, não em 2026-11-13

#### Scenario: Two changes while offline create two periods
- **GIVEN** a série com dois valores novos consecutivos desde a última atualização
- **WHEN** a atualização roda
- **THEN** são inseridos dois períodos, cada um com início no primeiro dia do seu valor

#### Scenario: Running twice is harmless
- **GIVEN** um período já inserido para 2026-11-06
- **WHEN** a atualização roda de novo com a mesma série
- **THEN** nenhum período duplicado é criado

### Requirement: Refresh failures keep the last known rate
Se o BCB estiver indisponível, responder com erro ou devolver corpo inválido
ou valor não positivo, a atualização MUST terminar sem inserir nem alterar
períodos, e a API MUST continuar estimando com o último período. Logs MUST
registrar só contagens e códigos, nunca valores da série nem a resposta bruta.

#### Scenario: BCB unavailable
- **GIVEN** o BCB respondendo erro 503
- **WHEN** a atualização roda
- **THEN** nenhum período é inserido e o estimado de um CDB CDI continua calculado com o último período

#### Scenario: Invalid value is ignored
- **GIVEN** a série com um valor "0" ou "-0.05" ou não numérico
- **WHEN** a atualização roda
- **THEN** nenhum período é inserido a partir desse valor

### Requirement: CDI series is shared data outside the titular's scope
Os períodos do CDI MUST ser dado de referência comum a todos os titulares, sem
dono. MUST NOT entrar na exportação de dados do titular, MUST NOT ser apagados
pela exclusão de conta e MUST NOT ser expostos por endpoint próprio.

#### Scenario: Export does not include the series
- **WHEN** um titular exporta seus dados
- **THEN** a exportação não traz períodos do CDI

#### Scenario: Account deletion keeps the series
- **GIVEN** períodos do CDI gravados e um titular com CDB CDI
- **WHEN** esse titular exclui a conta
- **THEN** os períodos do CDI continuam existindo
