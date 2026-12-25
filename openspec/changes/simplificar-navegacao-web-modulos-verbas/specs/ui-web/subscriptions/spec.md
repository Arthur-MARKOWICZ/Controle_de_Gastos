# ui-web/subscriptions Delta

## MODIFIED Requirements

### Requirement: Tela Assinaturas
O cliente web SHALL oferecer, no grupo Planejamento da navegação, a tela Assinaturas com total mensal, lista com indicação de pausada e de reajuste, sugestões e calendário de contas do mês, com navegação entre meses e estados de carregamento, vazio e erro. No empty state de lista vazia a tela SHALL oferecer o link **Ir para Verbas**.

#### Scenario: Ver assinaturas
- **GIVEN** a pessoa tem assinaturas e uma conta pendente
- **WHEN** abre Assinaturas
- **THEN** vê o total mensal, a lista e a conta com data e situação em texto

#### Scenario: Sem nada cadastrado
- **WHEN** não há assinaturas nem sugestões
- **THEN** a tela explica como cadastrar uma recorrência
- **AND** oferece o link Ir para Verbas

#### Scenario: Acesso premium negado
- **WHEN** a API responde `PREMIUM_REQUIRED`
- **THEN** a tela informa que o recurso é premium, sem mostrar erro genérico
