# Spec Delta

## ADDED Requirements

### Requirement: Travel in the month closing
Verba `TRAVEL` MUST NOT gerar sinais, aparecer em estouros, reduzir UNALLOCATED_INCOME nem ser destino de aporte do fechamento. No resumo, gastos de viagem em `BRL` SHALL entrar em `expenses`, e os de viagem em outra moeda MUST ficar fora de todos os valores.

#### Scenario: Viagem acima do planejado
- **GIVEN** uma viagem em BRL que passou "200.00" do planejado no mês fechado
- **WHEN** o titular consulta o fechamento
- **THEN** ela não aparece nos sinais nem nos estouros

#### Scenario: Resumo com viagem em outra moeda
- **GIVEN** no mês fechado, "1200.00" em verbas comuns, "300.00" em viagem em BRL e "500.00" em viagem em EUR
- **WHEN** o titular consulta o fechamento
- **THEN** expenses é "1500.00"

#### Scenario: Aporte do fechamento em viagem
- **WHEN** o titular tenta aportar em uma viagem pelo fechamento
- **THEN** a API responde 400 e nenhum aporte é criado
