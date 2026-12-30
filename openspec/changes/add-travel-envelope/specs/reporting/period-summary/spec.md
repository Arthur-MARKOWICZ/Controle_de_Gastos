# Spec Delta

## ADDED Requirements

### Requirement: Viagens em outras moedas têm tabela própria
As tabelas em reais do relatório por período MUST ignorar viagens em outra moeda. Havendo gastos delas no intervalo, o arquivo SHALL trazer uma tabela com mês, viagem, moeda e gastos, sem total que some moedas. A visibilidade MUST seguir a do detalhe por verba.

#### Scenario: Viagem em euro no período
- **GIVEN** gastos de `1200.50` em BRL e `300.00` em uma viagem em EUR em março
- **WHEN** o relatório de março é gerado
- **THEN** a linha de março mostra gastos `1200.50`
- **AND** a tabela de outras moedas mostra a viagem com `EUR` e `300.00`

#### Scenario: Sem viagem em outra moeda
- **WHEN** o intervalo não tem gastos em outra moeda
- **THEN** o arquivo não traz essa tabela

#### Scenario: Dependente ou terceiro
- **WHEN** quem é dependente na viagem, ou não tem relação com ela, gera o relatório
- **THEN** nem o nome nem os valores da viagem aparecem
