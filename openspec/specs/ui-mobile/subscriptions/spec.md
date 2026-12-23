# ui-mobile/subscriptions Specification

## Purpose
Dá à pessoa, no aplicativo Android, uma tela própria para acompanhar assinaturas e contas a pagar.

## Requirements

### Requirement: Tela Assinaturas
O aplicativo Android SHALL oferecer, a partir de Mais, a tela Assinaturas com total mensal, lista com indicação de pausada e de reajuste, sugestões e calendário de contas do mês, com navegação entre meses e estados de carregamento, vazio e erro.

#### Scenario: Ver assinaturas
- **GIVEN** a pessoa tem assinaturas e uma conta pendente
- **WHEN** abre Assinaturas
- **THEN** vê o total mensal, a lista e a conta com data e situação em texto

#### Scenario: Sem nada cadastrado
- **WHEN** não há assinaturas nem sugestões
- **THEN** a tela explica como cadastrar uma recorrência

#### Scenario: Acesso premium negado
- **WHEN** a API responde `PREMIUM_REQUIRED`
- **THEN** a tela informa que o recurso é premium, sem mostrar erro genérico

### Requirement: Decidir sobre sugestões
O aplicativo Android SHALL permitir aceitar uma sugestão, revisando valor e dia, ou ignorá-la.

#### Scenario: Aceitar
- **WHEN** a pessoa aceita uma sugestão
- **THEN** ela sai das sugestões e entra na lista

#### Scenario: Ignorar
- **WHEN** a pessoa ignora uma sugestão
- **THEN** ela some e não volta ao recarregar

### Requirement: Preferências e alertas novos
O aplicativo Android SHALL permitir ligar e desligar os dois tipos novos nas configurações de notificação e apresentar os alertas `PRICE_INCREASE` e `BILL_DUE` com texto próprio.

#### Scenario: Alerta de vencimento
- **WHEN** há um alerta `BILL_DUE` ativo
- **THEN** ele aparece como conta a vencer, não como saldo negativo
