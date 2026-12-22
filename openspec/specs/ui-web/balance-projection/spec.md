# balance-projection Specification

## Purpose

Prazo de meta e simulação de cenários na web.

## Requirements

### Requirement: Web shows and edits the goal deadline
A página Metas SHALL permitir ao proprietário informar, alterar e remover o prazo de uma meta de acumulação e MUST mostrar no card o aporte mensal necessário ou a situação (atingida, prazo vencido) recebidos da API, sem calcular dinheiro no cliente.

#### Scenario: Card with deadline
- **GIVEN** meta com `monthlyRequired` "333.34" e prazo "2027-02"
- **THEN** o card informa que faltam R$ 333,34 por mês até fevereiro de 2027

#### Scenario: Participant view
- **WHEN** um participante abre a meta compartilhada
- **THEN** vê o prazo sem controles para alterá-lo

### Requirement: Web simulates what-if scenarios
A página Metas SHALL oferecer uma simulação com corte por verba e aporte adicional por meta, mostrando cenário atual e simulado em 12 e 24 meses. A área MUST exibir texto visível dizendo que os valores são projeção com base nos dados de hoje, não promessa nem recomendação financeira. Carregamento, erro e falta de renda MUST ter estados próprios, e os campos MUST ter rótulos acessíveis.

#### Scenario: Compare scenarios
- **WHEN** o usuário informa um corte e simula
- **THEN** vê lado a lado o saldo atual e o simulado em 12 e 24 meses e o aviso de projeção

#### Scenario: Missing income
- **GIVEN** usuário sem renda
- **THEN** a área explica que é preciso informar a renda, sem mostrar valores
