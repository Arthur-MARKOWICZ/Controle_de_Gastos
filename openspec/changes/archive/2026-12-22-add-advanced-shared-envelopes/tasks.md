# Tasks

## 1. Base de dados e ADR

- [x] 1.1 Escrever ADR-0041 (verbas compartilhadas avançadas) e anotar em ADR-0026 que os papéis foram complementados
- [x] 1.2 Migração `V32`: colunas em `envelope` e `envelope_participant`, tabelas `pending_expense` e `settlement_payment`
- [x] 1.3 Atualizar `docs/privacy/inventario-de-dados.md` (consentimento de renda, pendências, pagamentos de acerto)

## 2. Perfis de participante (TDD)

- [x] 2.1 Testes falhando: permissões do `DEPENDENT` e do `MEMBER`, `403`/`404` para terceiros
- [x] 2.2 `PUT .../participants/{userId}/profile` e perfil em convite/listagem
- [x] 2.3 Filtro de leitura do ledger por perfil (dependente só vê os próprios)

## 3. Consentimento de renda (TDD)

- [x] 3.1 Testes falhando: uso/exibição, revogação, remoção apaga consentimento, ninguém consente por outro
- [x] 3.2 `PUT .../participants/me/income-consent` e interface pública de leitura de renda em `income`
- [x] 3.3 Garantir que renda não vai a logs nem eventos

## 4. Regras e divisão (TDD)

- [x] 4.1 Testes falhando: soma exata dos centavos, igualitária e proporcional, dependente fora, `INCOME_CONSENT_MISSING`
- [x] 4.2 `PUT/GET .../sharing-rules` e `GET .../split`

## 5. Acerto de contas (TDD)

- [x] 5.1 Testes falhando: saldos somam zero, transferências mínimas, exclusões, registro de recebimento
- [x] 5.2 `GET .../settlement` e `POST .../settlement/payments`

## 6. Aprovação de gastos (TDD)

- [x] 6.1 Testes falhando: limite da verba e do perfil, mesada, gasto do dono, decisão dupla `409`
- [x] 6.2 Registro de gasto devolve `202` pendente; listar, aprovar e rejeitar
- [x] 6.3 Eventos e alertas ao proprietário via `notifications/event-alerts`

## 7. Contrato e clientes

- [x] 7.1 Regenerar OpenAPI e clientes (ADR-0037)
- [x] 7.2 Web: regras e perfis, consentimento, divisão, acerto, fila de aprovação, visão do dependente (com testes)
- [x] 7.3 Android: mesmos fluxos (com testes); iOS preservado, sem afirmar teste

## 8. Verificação

- [x] 8.1 Testes de permissão ponta a ponta: nenhum participante lê o que não autorizou
- [x] 8.2 Rodar as verificações do README.md e `openspec validate add-advanced-shared-envelopes`
