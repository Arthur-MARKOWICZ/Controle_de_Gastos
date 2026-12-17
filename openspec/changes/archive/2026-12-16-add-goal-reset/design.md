# Design

## Context

- `LedgerService.availableAt` e `goalProgressFor` calculam GOAL como `base × meses desde a criação + aportes − gastos`, sem nenhum marco de reinício. `HistorySummary.accumulated` soma `availableAt` de todas as verbas visíveis.
- LIMIT/FIXED já reiniciam sozinhas (`resetsBalanceEachMonth`); o reset novo só vale para GOAL.
- Patch/archive de verba vivem em `EnvelopeService`/`EnvelopeController` (`POST /{id}/archive` devolve 204). Não há ADR sobre isso; sem cache, fila ou módulo novo.

## Goals / Non-Goals

**Goals:**
- Reiniciar a contagem de uma GOAL a partir do mês corrente sem perder lançamentos.
- Mesma regra em `goalProgress`, `available` e saldo acumulado do histórico.

**Non-Goals:**
- Outras finalidades, estouro negativo, desfazer, histórico de resets, desktop e MCP dedicado (ver proposal).

## Decisions

1. **Marco por verba (`goal_reset_month`, `DATE` do 1º dia, anulável) em vez de lançamento de ajuste.** Um EXPENSE de ajuste poluiria timeline, histórico e totais de consumo com gasto que não existiu. O marco preserva auditoria dos lançamentos e é uma coluna só. Alternativa descartada: tabela de resets (histórico de resets está fora do escopo).
2. **Início efetivo = `max(mês de criação, goal_reset_month)`**, aplicado apenas quando o mês consultado é `>= goal_reset_month`. Meses anteriores usam a regra antiga, então consultar setembro depois de um reset em outubro devolve o valor de então. Meses e somas de lançamentos usam `sumAmountBetween(início do mês de reset, fim da consulta)` no lugar de `sumAmountUpTo`.
3. **Aportes do próprio mês de reset continuam contando** (o marco é o 1º dia do mês). Assim, "volta ao que seria deste mês" inclui o que já foi feito neste mês.
4. **Elegibilidade na regra de domínio** (`Envelope.resetGoal(month, pending, available)`): só GOAL, não-sistema, não-arquivada; `pending = planejado − aportado > 0`, saldo disponível `> 0` e `goal_reset_month != mês corrente` (um segundo reset no mesmo mês não mudaria nada), senão `409`. A orquestração fica em `LedgerService.resetGoal(id)`, que checa o dono (participante → 403, terceiro ou arquivada → 404, finalidade errada → 400) e calcula o pendente; `EnvelopeService.resetGoal(envelope, month, pending, available)` só persiste. A dependência segue de `ledger` para `envelopes`, o que evita ciclo entre os módulos.
5. **Endpoint** `POST /api/v1/envelopes/{id}/reset-goal`, 204, exposto por `GoalResetController` (pacote `ledger.web`), com contrato atualizado em `docs/api/openapi.yaml` e `quality/api-contract`. O 409 vem de `GoalResetNotAllowedException` (código `GOAL_RESET_NOT_ALLOWED`), mapeada em `EnvelopeExceptionHandler`.
6. **Clientes** recarregam o resumo após o 204; o botão aparece para `role == owner` com `goalProgress.remainingAmount > 0`. Logo após um reset o botão continua visível e um novo clique devolve 409, que a UI mostra como "Nada pendente a reiniciar" (o marco não é exposto na API de propósito, para não ampliar o contrato). O servidor continua sendo a autoridade.
7. **Reset no mês de criação** não altera o cálculo (`goalStart` ignora marco que não é posterior ao mês de criação); é inofensivo e fica documentado como cenário.

## Risks / Trade-offs

- Só o último marco é guardado; resets sucessivos sobrescrevem o anterior e meses anteriores ao penúltimo reset voltam a ser calculados pela regra antiga. Aceito: vale o que o titular via em cada mês só enquanto o marco for o mesmo; mitigação futura seria a tabela de resets.
- Saldo disponível negativo com `pending > 0` (gastos acima do planejado) é rejeitado; o usuário pode achar estranho. O texto do 409 e da UI deve dizer "nada pendente a reiniciar".
- `availableAt` roda por verba no histórico; o custo extra é uma soma por GOAL com marco, sem cache (proibido sem ADR).
- Pressuposto registrado: um aporte acima do planejado não é "sobra" a descartar (só o pendente).
