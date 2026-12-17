# Tasks

## 1. Backend: modelo e regra (TDD)

- [x] 1.1 Escrever teste de integração falhando em `GoalResetApiIntegrationTest` cobrindo os cenários de `envelopes/goal-reset` (reset, mês seguinte, mês anterior, aporte no mês, 409, 403/404/400, histórico); verificar que falha por endpoint inexistente.
- [x] 1.2 Criar migration `V29__add_goal_reset_month.sql` (coluna `goal_reset_month DATE` anulável em `envelope`); verificar com o Flyway nos testes de integração.
- [x] 1.3 Adicionar `goalResetMonth` e `resetGoal(...)` em `Envelope` com as validações de elegibilidade; verificar com teste unitário do domínio.
- [x] 1.4 Ajustar `LedgerService.goalProgressFor` e `availableAt` para usar o marco (decisões 2 e 3); verificar com os cenários de planejado/aportado/saldo do teste 1.1.
- [x] 1.5 Adicionar `LedgerService.resetGoal` (dono, pendente positivo, sem reset no mês), `EnvelopeService.resetGoal` (persistência) e `GoalResetController` com `POST /api/v1/envelopes/{id}/reset-goal` e `GoalResetNotAllowedException` → 409; verificar com os cenários de autorização do teste 1.1.
- [x] 1.6 Garantir que `HistorySummary.accumulated` respeita o marco; verificar com o cenário "History after reset".

## 2. Contrato e clientes tipados

- [x] 2.1 Atualizar o OpenAPI e regenerar `mcp/src/generated/api.d.ts`; verificar com o teste de contrato (`quality/api-contract`) e o build do MCP.

## 3. Web

- [x] 3.1 Escrever teste falhando em `EnvelopeCard.test.tsx` (botão só para dono com pendente, confirmação, atualização dos valores, anúncio); verificar que falha.
- [x] 3.2 Implementar `resetGoal` em `web/src/lib/api.ts` e a ação "Reiniciar meta" com confirmação em `EnvelopeCard.tsx`; verificar com os testes de 3.1.
- [x] 3.3 Atualizar `Glossary.tsx` ("Meta de aporte" com acúmulo mensal e novo termo "Reiniciar meta") e `Glossary.test.tsx`; verificar com o teste do glossário.

## 4. Android (KMP)

- [x] 4.1 Escrever teste falhando em `FinanceDashboardControllerTest`/`EnvelopeCardActions` para a ação, incluindo 409; verificar que falha.
- [x] 4.2 Implementar a ação e a chamada em `EnvelopeCardActions.kt`, `EnvelopeCard.kt`, `EnvelopeContract.kt` e `AndroidApiGateway.kt`, com confirmação; verificar com os testes de 4.1.

## 5. Verificação final

- [x] 5.1 Rodar as verificações do `README.md` (backend, web, mobile, `openspec validate add-goal-reset`) e `bash ~/.claude/skills/token/scripts/token.sh update .`; verificar que tudo passa. Sem commit nem push.
