# Tasks

Pré-requisito: `add-timeline-endpoint` (#121) implementada (cursor, comparador e `TimelineService` existem).

## 1. Contrato do item e tipos

- [x] 1.1 Teste do serviço: `types` aceita os seis valores e valor desconhecido continua 400; item de `MONTH_CLOSING` sem `amount` serializa sem quebrar (falha primeiro)
- [x] 1.2 Acrescentar os quatro valores a `TimelineType`; `TimelineEvent` ganha `entryId` e `summary` e passa a aceitar `amount`/`description` nulos; filtro `author`/`q` tratam as fontes novas como do titular

## 2. Edição e exclusão (revisões)

- [x] 2.1 Teste de repositório: "depois" derivado da revisão seguinte e do estado atual, duas edições do mesmo gasto, edição seguida de exclusão, mudança só de verba, período em America/Sao_Paulo (incluindo 23:30 local), `q`, cursor com empate de instante e isolamento por dono (falha primeiro)
- [x] 2.2 Consulta keyset nativa em `LedgerEntryRevisionRepository` (CTE com `LEAD`, `COALESCE` com `ledger_entry`, `LIMIT size + 1`)
- [x] 2.3 Teste do serviço: `summary` só com campos alterados, formato "Valor: R$ 86,40 → R$ 90,00", "Verba alterada", "Sem alterações"; exclusão com valor e descrição anteriores; gasto excluído não volta como `EXPENSE` (falha primeiro)
- [x] 2.4 Mapear revisões para `EXPENSE_EDITED`/`EXPENSE_DELETED` e montar o `summary` no `TimelineService`

## 3. Recorrência confirmada

- [x] 3.1 Teste de repositório: só `CONFIRMED`, valor efetivo do gasto gerado (diferente do sugerido), descrição da recorrência ou da verba, período, `q`, cursor e dono (falha primeiro)
- [x] 3.2 Consulta keyset em `RecurringOccurrenceRepository` e mapeamento para `RECURRING_CONFIRMED`

## 4. Fechamento de mês

- [x] 4.1 Teste: um evento por mês marcado como visto, `description` = mês, sem `amount`, `id` estável entre chamadas, período e cursor aplicados, isolamento por dono (falha primeiro)
- [x] 4.2 Consulta por `owner_id` e `seen_at` em `MonthClosingAckRepository`, cursor filtrado em memória, mapeamento para `MONTH_CLOSING`

## 5. Integração no feed

- [x] 5.1 Teste do serviço: um evento de cada tipo com `types` isolado e combinado, ordem mista, percorrer 5 itens com size 2 sem duplicar nem perder, `author` `ME`/`OTHERS`, participante e terceiro sem eventos de sistema, sem sessão 401 (falha primeiro)
- [x] 5.2 `TimelineService` junta as fontes novas conforme `types`, sem consultar a fonte desligada; reaproveitar a normalização de `q`
- [x] 5.3 Teste de controller/integração de `GET /api/v1/timeline` com os seis tipos (200, 400 para tipo desconhecido, `null` e strings decimais)
- [x] 5.4 Regenerar o contrato OpenAPI conforme o ADR-0037 (campos novos e nulabilidade) e rodar `ModularityTest`

## 6. Fechamento

- [x] 6.1 Rodar as verificações do README.md (backend) e `graphify update .`
