# expense-approval Specification

## Purpose

Faz o gasto de participante acima de um limite configurável aguardar aprovação do proprietário antes de entrar no ledger.

## Requirements

### Requirement: Expenses above the limit become pending
Ao registrar `EXPENSE` em verba compartilhada, o participante com valor acima do limite efetivo (limite próprio do perfil, senão `approvalThreshold` da verba) ou que faria os gastos sem aprovação do mês ultrapassarem a mesada SHALL receber `202` com o gasto `PENDING`, sem lançamento no ledger e sem alterar saldos, alertas ou acerto. Valor até o limite SHALL ser registrado normalmente (`201`). O proprietário MUST NOT ter gastos pendentes.

#### Scenario: Gasto acima do limite
- **GIVEN** `approvalThreshold="200.00"` na verba de A e B `MEMBER`
- **WHEN** B registra um gasto de `"250.00"`
- **THEN** a API responde `202` com status `PENDING`
- **AND** o saldo da verba não muda

#### Scenario: Gasto dentro do limite
- **WHEN** B registra `"200.00"` com o mesmo limite
- **THEN** a API responde `201` e o ledger recebe o lançamento

#### Scenario: Gasto do proprietário
- **WHEN** A registra `"900.00"` na própria verba com limite de `"200.00"`
- **THEN** o lançamento é criado sem aprovação

#### Scenario: Mesada excedida
- **GIVEN** C `DEPENDENT` com mesada `"100.00"` e `"80.00"` já gastos no mês
- **WHEN** C registra `"30.00"`
- **THEN** o gasto fica `PENDING`

### Requirement: Only the owner decides
`GET /api/v1/envelopes/{envelopeId}/approvals` e `POST .../approvals/{id}/approve|reject` SHALL ser permitidos só ao proprietário; o solicitante SHALL ver apenas os próprios pendentes. Aprovar SHALL criar o lançamento com o solicitante como autor e a data original; rejeitar SHALL manter o ledger intacto. Decidir duas vezes SHALL responder `409`.

#### Scenario: Aprovação
- **GIVEN** o gasto pendente de B de `"250.00"`
- **WHEN** A aprova
- **THEN** o lançamento existe com autor B e o status é `APPROVED`

#### Scenario: Rejeição
- **WHEN** A rejeita o pendente de B
- **THEN** o status é `REJECTED` e o ledger não muda

#### Scenario: Participante tenta decidir
- **WHEN** B tenta aprovar o próprio pendente
- **THEN** a API responde `403` e o status continua `PENDING`

#### Scenario: Decisão repetida
- **GIVEN** um pendente já aprovado
- **WHEN** A aprova de novo
- **THEN** a API responde `409`

#### Scenario: Aviso ao proprietário
- **WHEN** B cria um gasto pendente
- **THEN** A recebe um alerta de evento sem valor nem descrição no texto de log

### Requirement: Decisions are serialized and removal closes pending items
Decisões concorrentes sobre o mesmo pendente SHALL se serializar: uma vence e a outra recebe `409`, com um único lançamento. Remover o participante SHALL rejeitar os pendentes dele, de modo que o reconvite não herde pendências antigas.

#### Scenario: Dupla aprovação simultânea
- **WHEN** A aprova o mesmo pendente duas vezes ao mesmo tempo
- **THEN** uma resposta é `200`, a outra é `409` e o ledger tem um só lançamento

#### Scenario: Remoção do participante
- **GIVEN** B tem um gasto pendente
- **WHEN** A remove B e o convida de novo
- **THEN** o pendente antigo está `REJECTED` e não pode mais ser aprovado

### Requirement: Envelope responses expose sharing indicators
`GET /api/v1/envelopes`, `GET /api/v1/envelopes/{id}` e `GET /api/v1/ledger/summary` SHALL incluir `shared` (a verba tem participantes, ou o usuário é participante) e `pendingApprovalCount` (gastos pendentes de aprovação; `0` para quem não é o proprietário).

#### Scenario: Contagem para o proprietário
- **GIVEN** B tem 2 gastos pendentes na verba de A
- **WHEN** A consulta a verba
- **THEN** `shared=true` e `pendingApprovalCount=2`
- **WHEN** B consulta a mesma verba
- **THEN** `shared=true` e `pendingApprovalCount=0`
