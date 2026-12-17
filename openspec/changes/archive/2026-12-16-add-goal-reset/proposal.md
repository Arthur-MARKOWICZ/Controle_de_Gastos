# Proposal

## Why

A meta de aporte (GOAL) acumula o valor planejado mês a mês: com base de 100 e só 20 aportados, no mês seguinte o planejado é 200 e faltam 180. Isso é intencional, mas hoje não há como o titular "começar do zero" quando decide abrir mão do que ficou pendente — o acúmulo só cresce desde a criação da verba. O titular quer um botão de reiniciar que volte a mostrar apenas o valor daquele mês (base 100 → planejado 100).

## What Changes

- Nova ação **Reiniciar meta** para verbas GOAL: grava um marco (mês corrente em America/Sao_Paulo) a partir do qual planejado, aportado e saldo voltam a ser contados.
- O reset só zera o **pendente positivo**. Estouro/saldo negativo fica fora (rejeitado, sem efeito).
- Lançamentos anteriores ao marco **não** são apagados nem alterados; meses anteriores ao marco continuam sendo consultados com a regra antiga.
- `goalProgress` e `available` da GOAL, e o saldo acumulado do histórico, passam a respeitar o marco.
- Web e Android ganham o botão (ação secundária do dono) com confirmação.
- Glossário (web) passa a explicar a meta de aporte com acúmulo mensal e o termo "Reiniciar meta".
- Migration `V29`: coluna anulável `goal_reset_month` em `envelope`.
- Sem **BREAKING**: o campo novo é opcional e o comportamento sem marco é idêntico ao atual.

## Capabilities

### New Capabilities
- `envelopes/goal-reset`: reiniciar a contagem acumulada de uma meta de aporte, regras de elegibilidade, autorização e efeito sobre planejado, aportado e saldo.

### Modified Capabilities
- `ui-web/envelope-card`: ação secundária "Reiniciar meta" no card da GOAL e entradas do glossário.
- `ui-mobile/cartao-de-verba`: ação "Reiniciar meta" no cartão da GOAL no Android.

## Impact

- Backend: `Envelope` (novo campo + método `resetGoal`), `EnvelopeService` (persistência), `LedgerService.resetGoal` / `goalProgressFor` / `availableAt` / `HistorySummary.accumulated`, `GoalResetController` (novo endpoint), migration `V29`, contrato OpenAPI (`quality/api-contract`) e cliente tipado do MCP regenerado.
- Web: `EnvelopeCard`, `api.ts`, `Glossary.tsx` (+ testes).
- Android (KMP): `EnvelopeCard.kt`, `EnvelopeCardActions.kt`, `AndroidApiGateway.kt` (+ testes).
- ADRs: nenhum restringe a mudança nem precisa ser atualizado (sem cache, fila ou módulo novo).

### Fora do escopo
- Reset de SAVINGS_TARGET, ANNUAL_EXPENSE, LIMIT e FIXED.
- Zerar estouro/saldo negativo; "desfazer" um reset; histórico de resets (só o último marco é guardado).
- Reset por participante (apenas o dono) e reset em mês passado ou futuro.
- Desktop (Tauri) e ferramenta MCP dedicada ao reset (o cliente tipado só é regenerado).
- Notificações sobre o reset.
