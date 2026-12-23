# Spec Delta

## ADDED Requirements

### Requirement: Alerta de reajuste
Quando uma confirmação registrar reajuste e o dono tiver `PRICE_INCREASE` ligado, o sistema SHALL criar um alerta in-app `PRICE_INCREASE`, sem valores nem descrição, e enviar push. Com o tipo desligado, MUST NOT criar alerta.

#### Scenario: Tipo ligado
- **GIVEN** `PRICE_INCREASE` ligado
- **WHEN** o dono confirma uma assinatura por valor maior
- **THEN** há um alerta `PRICE_INCREASE` só para ele, sem "44.90" nem a descrição

#### Scenario: Tipo desligado
- **WHEN** a confirmação tem reajuste e o tipo está desligado
- **THEN** nenhum alerta é criado

### Requirement: Alerta de conta a vencer
Na véspera do vencimento (America/Sao_Paulo), o sistema SHALL criar para o dono com `BILL_DUE` ligado um alerta in-app `BILL_DUE` por recorrência de despesa ativa ou gasto anual que vence no dia seguinte, e enviar push. MUST haver no máximo um por conta a pagar e vencimento, mesmo após dispensa ou reinício. O alerta MUST NOT conter valor nem descrição.

#### Scenario: Véspera
- **GIVEN** `BILL_DUE` ligado e uma assinatura no dia 10
- **WHEN** o job roda em 09/01 uma ou mais vezes
- **THEN** existe um único alerta `BILL_DUE` para esse vencimento

#### Scenario: Desligado, pausada ou excluída
- **WHEN** o tipo está desligado, ou a recorrência está pausada ou excluída
- **THEN** nenhum alerta é criado

#### Scenario: Participante não recebe
- **GIVEN** a verba é compartilhada com B, que ligou `BILL_DUE`
- **WHEN** a conta de A vence no dia seguinte
- **THEN** B não recebe alerta
