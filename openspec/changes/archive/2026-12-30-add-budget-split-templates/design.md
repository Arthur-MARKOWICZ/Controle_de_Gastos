# Design

## Context

- A renda mensal é do módulo `income`; `envelopes` já a consulta (`IncomeQuery`) e valida cada verba nova em `EnvelopeService.ensureFitsIncome`.
- A alocação comprometida (`MonthlyCommittedAllocation`) soma bases de verbas comuns e parcelas de gasto anual; `SAVINGS_TARGET` e viagem não consomem renda.
- `POST /api/v1/envelopes` cria uma verba por vez. Criar o lote pelo cliente deixaria criação pela metade em caso de falha.
- Não há onboarding na web nem no Android.

## Goals / Non-Goals

**Goals:** ponto de partida em percentuais; prévia imediata; lote atômico; divisão salva para reabrir o fluxo; web e Android com a mesma regra.

**Non-Goals:** onboarding, comparação com o real, recálculo automático, rendas extras, desktop, MCP e iOS.

## Decisions

### 1. Fica no módulo `envelopes`
Contrato `GET` e `POST /api/v1/envelopes/budget-split`. O resultado são verbas e a validação é a de alocação já existente. Alternativa descartada: módulo `budgeting`, que só repassaria chamadas. O segmento literal `budget-split` tem precedência sobre `/{id}`.

### 2. Modelos são constantes dos clientes
Os três modelos são poucos e fixos; um endpoint ou tabela de modelos não se paga. A API recebe `template` (`SIXTY_TWENTY`, `FIFTY_THIRTY_TWENTY`, `CUSTOM`) só para reabrir a tela.

### 3. Prévia no cliente, regra no servidor
A prévia precisa responder a cada tecla, então web e Android calculam `floor(centavos × percentual / 100)` com os recursos que já usam: `BigInt` em `web/src/lib/money.ts` e o `Money` em centavos do `shared`. O servidor continua em `BigDecimal` e não recalcula valores por percentual, porque a pessoa pode editá-los na revisão. Ele garante: soma dos percentuais ≤ 100 e soma das verbas ≤ disponível.

O arredondamento para baixo é uma escolha explícita de exibição, não um arredondamento na fronteira: o que trafega já tem duas casas e a sobra aparece como não alocada.

### 4. Percentuais inteiros sobre o disponível
Inteiros de 1 a 100 cobrem os modelos e evitam uma segunda regra de casas decimais. A base é o disponível, não a renda bruta, como pede a issue para quem já tem verbas. A tela mostra a base usada.

### 5. Confirmação atômica e protegida contra repetição
Numa transação: (1) upsert da linha `budget_split` da pessoa, que trava essa linha e serializa confirmações simultâneas; (2) recalcular o disponível; (3) comparar com `expectedAvailable` e responder `409 BUDGET_SPLIT_STALE` se diferente; (4) criar as verbas pelo mesmo caminho de `EnvelopeService.create`; (5) gravar as partes. Qualquer falha desfaz tudo, inclusive o upsert.

Alternativa descartada: chave de idempotência, que exigiria armazenamento extra. A trava não cobre uma criação avulsa de verba no mesmo instante, limitação que a criação avulsa já tem hoje.

### 6. Persistência
`V56`:
- `budget_split(owner_id uuid PK, template varchar(24), updated_at timestamptz)`
- `budget_split_part(owner_id uuid FK ON DELETE CASCADE, position int, name varchar(80), purpose varchar(20), wealth_allocation boolean, percentage int CHECK 1..100, PK (owner_id, position))`

Sem vínculo com `envelope`. `privacy` exporta e apaga as duas tabelas explicitamente, porque a linha de `user_account` permanece (ADR-0023). Nada de percentuais ou valores em log.

### 7. Tipos das partes
Reserva de emergência e investimento usam `GOAL` ("Meta de aporte"): acumulam e consomem renda todo mês. `SAVINGS_TARGET` foi descartado porque não reserva renda e exige valor-alvo.

### 8. Clientes
- **Web:** página `/verbas/dividir` (três passos: modelo, percentuais, revisão), com título registrado em `page-titles.ts`; botão em `VerbasPage` e convite após `IncomeForm` no `Dashboard`. Sem item novo de navegação. Segue `DESIGN.md`.
- **Android:** nova rota em `Navigation.kt`, tela própria no `shared`, contrato e gateway no padrão existente; entradas na lista de verbas e após o diálogo de renda.

## Risks / Trade-offs

- A regra de arredondamento existe em dois clientes → os mesmos exemplos das specs viram testes nos dois.
- Divisão salva sobre o disponível pode produzir outros valores ao reabrir, com mais verbas criadas → a tela mostra a base atual.
- Meses futuros com parcela anual maior podem comprometer mais que o mês corrente → comportamento igual ao da criação avulsa.
- "Montar do zero" começa vazio e pode intimidar → abre com uma parte em branco.

## Migration Plan

Migration só cria tabelas; rollback do app não exige desfazê-la.

## Open Questions

Nenhuma.
