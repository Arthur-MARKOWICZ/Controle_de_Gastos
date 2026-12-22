# balance-projection Specification

## Purpose

Prazo de meta e simulação de cenários no Android.

## Requirements

### Requirement: Android shows and edits the goal deadline
A tela de Metas do Android SHALL permitir ao proprietário informar, alterar e remover o prazo de uma meta de acumulação e MUST mostrar o aporte mensal necessário ou a situação recebidos da API.

#### Scenario: Card with deadline
- **GIVEN** meta com `monthlyRequired` "333.34" e prazo "2027-02"
- **THEN** o card informa R$ 333,34 por mês até fevereiro de 2027

#### Scenario: Participant view
- **WHEN** um participante vê a meta compartilhada
- **THEN** não há controle para alterar o prazo

### Requirement: Android simulates what-if scenarios
A partir de Metas, o Android SHALL abrir uma tela de simulação com corte por verba e aporte adicional por meta, mostrando atual e simulado em 12 e 24 meses. A tela MUST dizer que é projeção, não promessa nem recomendação, e MUST tratar carregamento, erro e falta de renda.

#### Scenario: Compare scenarios
- **WHEN** o usuário informa um aporte adicional e simula
- **THEN** vê o mês previsto de cada meta antes e depois e o aviso de projeção
