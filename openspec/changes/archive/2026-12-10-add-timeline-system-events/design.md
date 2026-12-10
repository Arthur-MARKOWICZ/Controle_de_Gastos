# Design

## Context

- A change `add-timeline-endpoint` (#121) define `TimelineService`, `TimelineEvent`, `TimelineType`, cursor `(occurredAt, createdAt, id)` e o contrato "uma consulta keyset por fonte, merge em memória". Esta change só acrescenta fontes; ela depende dessa implementação.
- `ledger_entry_revision` (ADR-0027, V15) guarda o estado **anterior** (`previous_amount`, `previous_description`, `previous_envelope_id`), `action` (`EDIT`/`DELETE`), `owner_id` (dono da verba), `actor_user_id` e `changed_at`. Não guarda o "depois"; ele se deriva da revisão seguinte do mesmo gasto ou do estado atual. Índice `(owner_id, changed_at desc, id desc)` já existe.
- `month_closing_ack` (ADR-0036, V25): PK `(owner_id, month)` + `seen_at`; sem UUID, sem valores. Há no máximo uma linha por mês e titular.
- `recurring_occurrence` (ADR-0031): `status`, `ledger_entry_id`, `resolved_at`; o dono é o da verba (`envelope_id`) e a descrição vem de `recurring_entry`.
- A listagem de revisões hoje só serve o titular da verba (`LedgerService.listRevisions`); o feed mantém a mesma regra.

## Goals / Non-Goals

**Goals:**
- Os quatro novos tipos no feed, filtráveis por `types`, com teste por tipo.
- Zero migração, zero tabela nova, mesmo contrato de cursor.

**Non-Goals:**
- UI, anotações no feed, participante ver edição/exclusão, tabela `timeline_event`, desfazer exclusão, mudar `/history`.

## Decisions

1. **Tipos.** `TimelineType` ganha `MONTH_CLOSING`, `RECURRING_CONFIRMED`, `EXPENSE_EDITED`, `EXPENSE_DELETED`. Sem `INCOME_*` de auditoria: rendas extras não têm trilha de revisão. Cliente que não conhece um valor deve ignorá-lo (o contrato já previa novos tipos).
2. **Momento do evento.** Eventos de sistema usam o instante em que ocorreram: `createdAt` = `changed_at` / `seen_at` / `resolved_at`; `occurredAt` = `createdAt` em America/Sao_Paulo (`LocalDate`). Responde à decisão da #115 ("edições e exclusões entram no horário em que foram feitas"). Entre eventos de sistema a ordem `(occurredAt, createdAt, id)` coincide com `(instante, id)`, mas o cursor pode vir de um gasto (data escolhida pela pessoa, `createdAt` diferente), então o keyset de cada fonte de sistema compara o dia do cursor convertido em instantes: `instante < início do dia` ou (`instante < fim do dia` e `(instante, id)` anteriores ao cursor). `from`/`to` viram `[from 00:00, to+1 00:00)` em America/Sao_Paulo (o projeto não tem bean de zona: `TimelineService` usa a constante `ZoneId` America/Sao_Paulo, como `StockLotService`/`ReportingService`).
3. **Edição: "antes → depois".** Consulta nativa com CTE: `LEAD(previous_amount)`/`LEAD(previous_description)` sobre `PARTITION BY ledger_entry_id ORDER BY changed_at, id` dá o "depois" da revisão; sem próxima revisão, `COALESCE` com `ledger_entry.amount`/`description`. Filtros de período, `q`, cursor e `LIMIT size + 1` ficam na consulta externa (a janela precisa ver todas as revisões do gasto). Linhas `EDIT` viram `EXPENSE_EDITED` (`amount`/`description` = depois), linhas `DELETE` viram `EXPENSE_DELETED` (`amount`/`description` = `previous_*`). Uma consulta, duas projeções.
4. **`summary`.** Montado em `TimelineService`, só em `EXPENSE_EDITED`: partes "Valor: R$ 86,40 → R$ 90,00" e "Descrição: Mercado → Supermercado" apenas para o que mudou, unidas por "; ". Formato monetário pt-BR com `String.format(pt-BR, "R$ %,.2f")` (o projeto não tem formatador compartilhado); o valor estruturado continua em `amount`. A edição também pode mover o gasto de verba (`LedgerService.editExpense` aceita `destinationEnvelopeId`): o `LEAD` inclui `previous_envelope_id` e, se mudou, o `summary` ganha a parte "Verba alterada". Edição sem nenhuma mudança visível usa "Sem alterações".
5. **Fechamento de mês.** Fonte pequena (no máximo uma linha por mês): consulta por `owner_id` e `seen_at` no período, ordenada, e o filtro do cursor aplicado em memória. Não precisa de keyset SQL. `id` do evento = `UUID.nameUUIDFromBytes("month-closing|" + ownerId + "|" + month)`; `description` = mês ("2026-11"); `amount` nulo. `q` casa com o mês.
6. **Recorrência confirmada.** Consulta keyset por `(resolved_at, id)` em `recurring_occurrence` com `status = 'CONFIRMED'`, junta `ledger_entry` (valor efetivo) e `recurring_entry` (descrição; se vazia, nome da verba) e restringe a verbas do titular. `id` = id da ocorrência, `entryId` = `ledger_entry_id`.
7. **Autoria e visibilidade.** Todas as quatro fontes só consultam por dono do titular autenticado; `author = OTHERS` desliga as quatro (como a renda extra), `ME`/ausente liga. Participante só recebe `EXPENSE` das verbas compartilhadas.
8. **Contrato do item.** `TimelineEvent` ganha `entryId` e `summary` (ambos anuláveis); `amount` e `description` ficam anuláveis (hoje não nulos) porque `MONTH_CLOSING` não tem valor e a descrição de um gasto pode ser nula. `amount` é omitido do JSON quando nulo (`@JsonInclude(NON_NULL)`) e o OpenAPI o descreve como propriedade opcional; `description`, `entryId` e `summary` seguem `null` explícito (ADR-0037). Mudança aditiva: clientes antigos continuam funcionando.
9. **Camadas e log.** Sem classes novas além de métodos nos repositórios existentes e extensão do `TimelineService`. Não registrar `q`, descrições nem valores em logs.
10. **Canais.** Só API. Web, Android, desktop e MCP ficam fora e são sub-issues da #115.

## Risks / Trade-offs

- A janela `LEAD` percorre todas as revisões do dono antes de filtrar o período; com o índice por `owner_id` e volume pessoal é aceitável. Se ficar lenta, restringir por `ledger_entry_id` do período ou evoluir para a tabela `timeline_event` (débito já declarado na #115).
- Mais fontes aumentam o custo por requisição para até `6 × (size + 1)` linhas; ainda limitado por `size ≤ 100`.
- Depende da #121: se a ordem ou o cursor mudarem lá, esta change acompanha. Arquivar a #121 antes, para a spec `ledger/timeline` existir em `openspec/specs/` quando esta for arquivada.
- Participantes não veem edição/exclusão que o titular faz em gasto deles; é a regra atual de revisões e mudar exige decisão de privacidade própria.

## Open Questions

- Mostrar edições/exclusões de gastos que a pessoa autora numa verba alheia? Fica para depois; hoje a trilha é só do titular.
