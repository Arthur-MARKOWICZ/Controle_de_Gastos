## MODIFIED Requirements

### Requirement: Monthly portfolio history
O sistema SHALL guardar, por titular e mês, o custo e o valor bruto atual por classe (renda fixa, Tesouro, poupança, ações, FIIs, Fiagros) e `complete`. A última gravação do mês vale. Não há dados anteriores à implantação e o sistema MUST NOT estimá-los. Meses já gravados antes da classe Fiagro MUST trazê-la com "0.00", sem redistribuir os valores das outras classes.

#### Scenario: Same month is updated
- **WHEN** a rotina roda duas vezes no mesmo mês
- **THEN** há um só registro, com os valores da segunda

#### Scenario: Missing price
- **GIVEN** uma ação sem cotação
- **THEN** o mês é gravado com `complete` false

#### Scenario: Month recorded before Fiagros
- **WHEN** o titular consulta um mês gravado antes desta mudança
- **THEN** a classe Fiagros tem custo e valor "0.00" e as demais não mudam
