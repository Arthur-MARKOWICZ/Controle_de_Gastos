# business/business-revenue Specification

## Purpose
Registra o faturamento do negócio e, para o MEI, acompanha o limite anual legal com indicação de fonte e alertas de aproximação.

## Requirements

### Requirement: Register business revenue
O titular com perfil SHALL registrar, listar por ano e remover receitas do negócio com valor positivo em string decimal de duas casas, descrição de 1 a 120 caracteres e data de recebimento. A receita MUST NOT alterar renda, renda extra, verbas nem saldo pessoal.

#### Scenario: Registered revenue
- **WHEN** o titular registra "1500.00" recebido em "2027-02-10"
- **THEN** o faturamento de 2027 soma "1500.00" e a renda pessoal não muda

#### Scenario: Invalid value
- **WHEN** o valor é "0.00" ou tem três casas decimais
- **THEN** a API responde 400

#### Scenario: Someone else's revenue
- **WHEN** outro usuário, mesmo participante de uma verba do titular, tenta remover a receita
- **THEN** a API responde 404

### Requirement: Annual MEI limit with source
Para `MEI`, a API SHALL informar faturamento, limite, percentual e restante do ano, com a lei de origem e a data de conferência. Limite: "81000.00" até 2026, "110000.00" em 2027 e "140000.00" a partir de 2028. `AUTONOMOUS` MUST NOT ter limite.

#### Scenario: Full year
- **GIVEN** MEI aberto em 2025 com receitas de "55000.00" em 2027
- **WHEN** consulta 2027
- **THEN** limite é "110000.00", restante "55000.00" e a fonte é a LC 238/2026

#### Scenario: Autonomous
- **WHEN** um `AUTONOMOUS` consulta o ano
- **THEN** recebe o faturamento sem limite

### Requirement: Proportional limit in the opening year
No ano de abertura, o limite SHALL ser o valor mensal ("6750.00" até 2026, "9166.67" em 2027, "11666.67" a partir de 2028) vezes os meses da abertura a dezembro, contando fração como mês inteiro, e MUST NOT passar do limite anual.

#### Scenario: Opened in March 2027
- **GIVEN** abertura em "2027-03-15"
- **WHEN** consulta 2027
- **THEN** o limite é "91666.70"

#### Scenario: Opened in January 2027
- **GIVEN** abertura em "2027-01-02"
- **WHEN** consulta 2027
- **THEN** o limite é "110000.00"

### Requirement: Alert when approaching the limit
Com `MEI_LIMIT` ligado, o sistema SHALL criar um alerta quando o faturamento do ano atingir 80% do limite e outro em 100%, no máximo um por faixa e ano. Se as duas faixas forem cruzadas juntas, só o de 100% é criado. Valores MUST NOT ir no push nem em logs.

#### Scenario: Crossing 80 percent
- **GIVEN** limite "110000.00" e faturamento "87999.99"
- **WHEN** o titular registra "0.01"
- **THEN** um alerta de 80% é criado

#### Scenario: Removed and registered again
- **GIVEN** alerta de 80% já criado no ano
- **WHEN** a receita é removida e registrada de novo
- **THEN** nenhum alerta novo é criado

#### Scenario: Opt-out
- **GIVEN** `MEI_LIMIT` desligado
- **WHEN** o faturamento passa de 100%
- **THEN** nenhum alerta é criado e a consulta mostra o percentual
