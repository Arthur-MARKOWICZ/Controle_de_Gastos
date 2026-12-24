# Spec Delta

## MODIFIED Requirements

### Requirement: Opt-in por tipo de notificação
A API SHALL manter, por conta, uma preferência booleana para cada tipo:
`DAILY_REMINDER`, `NEGATIVE_BALANCE`, `SHARED_EXPENSE`, `PRICE_INCREASE`,
`BILL_DUE`, `MEI_LIMIT` e `DAS_DUE`. Toda preferência SHALL começar desligada. Nenhum aviso de um tipo
desligado SHALL ser entregue por push ou notificação do sistema.

#### Scenario: Conta nova sem consentimento
- **GIVEN** uma conta recém-criada
- **WHEN** a pessoa consulta suas preferências de notificação
- **THEN** os sete tipos aparecem desligados

#### Scenario: Ativar um tipo
- **GIVEN** uma conta autenticada com `NEGATIVE_BALANCE` desligado
- **WHEN** a pessoa ativa `NEGATIVE_BALANCE`
- **THEN** a preferência fica ligada
- **AND** os demais tipos não mudam

### Requirement: Atualização compatível com clientes antigos
Uma atualização de preferências que não informe `PRICE_INCREASE`, `BILL_DUE`, `MEI_LIMIT` ou `DAS_DUE` SHALL ser aceita e manter o valor atual do tipo omitido.

#### Scenario: Cliente antigo salva o lembrete
- **GIVEN** `BILL_DUE` ligado
- **WHEN** um cliente envia só os campos anteriores
- **THEN** a atualização é aceita e `BILL_DUE` continua ligado
