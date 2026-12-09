# Design

## Context

- `ledger` já lista gastos visíveis (`LedgerEntryRepository.findHistory`: dono ou participante, filtros `q`/autor) e já depende de `income` via `IncomeQuery` (`@NamedInterface("query")`). O feed cabe no `ledger` sem módulo novo nem ADR.
- `LedgerEntry.occurredAt` é `LocalDate`; `createdAt` é `Instant`. `IncomeEntry` tem `occurredOn` (`LocalDate`) e `createdAt`. Não existe hora do evento além de `createdAt`.
- Rendas extras são só do titular (ADR-0038). A renda mensal fixa não tem data própria e fica fora.
- O protótipo `docs/ideas/issue-115-linha-do-tempo.html` prevê agregar também fechamentos, recorrências e edições em sub-issues futuras; o contrato deve permitir novos `TimelineType` sem quebrar clientes.

## Goals / Non-Goals

**Goals:**
- Feed ordenado e estável, paginado por keyset, sem duplicar nem perder item.
- Reusar as regras de visibilidade e de busca do histórico.

**Non-Goals:**
- UI, resumo do período, eventos de sistema (fechamento, recorrência, edição, exclusão), tabela de eventos, índices novos, cache.

## Decisions

1. **Chave de ordenação `(occurredAt, createdAt, id)` desc.** A issue pede `(occurredAt desc, id desc)`, mas `occurredAt` é só data; usar apenas `id` (UUID aleatório) daria ordem arbitrária dentro do dia. Acrescentar `createdAt` mantém "mais recente primeiro" real e continua determinístico. `TimelineEvent` expõe `occurredAt` (`LocalDate`) e `createdAt` (`Instant`).
2. **Keyset em cada fonte, merge em memória.** Cada repositório devolve os `size + 1` primeiros itens estritamente após o cursor, já ordenados; `TimelineService` junta as duas listas, ordena com o mesmo comparador, corta em `size` e gera `nextCursor` se sobrou item. Custo por requisição é no máximo `2 × (size + 1)` linhas, sem `OFFSET`. Condição keyset em JPQL: `(occurredAt < :d) OR (occurredAt = :d AND createdAt < :c) OR (occurredAt = :d AND createdAt = :c AND id < :id)`.
3. **Comparação de `id`.** `UUID.compareTo` do Java é com sinal; `uuid` no PostgreSQL compara byte a byte sem sinal. Para as duas ordens coincidirem, o comparador Java compara `id.toString()` (hex minúsculo, mesma ordem sem sinal).
4. **Precisão de `createdAt`.** O PostgreSQL guarda microssegundos; o cursor usa o `Instant` lido do banco (já truncado), não o gerado em memória, para o empate `createdAt = :c` casar.
5. **Cursor opaco.** `Base64Url("occurredAt|createdAtISO|id")` produzido e lido só em `TimelineService`; qualquer falha de decodificação vira `IllegalArgumentException` → 400 pelo handler existente. Não é assinado: o cursor só carrega posição, e a autorização é reaplicada em toda consulta.
6. **Tipos.** `enum TimelineType { EXPENSE, INCOME }`; `types` vazio = todos. Fonte desligada não é consultada.
7. **Autor.** Reusa `LedgerEntryRepository.AuthorFilter`. Renda extra é autoria do titular: incluída com `ME`/`ANY`, excluída com `OTHERS`.
8. **Busca.** Reusa a normalização de `q` do `LedgerService` (trim, escape de `%`/`_`, máximo 140), extraída para método compartilhado em vez de duplicada. Rendas filtram por `LOWER(description) LIKE :pattern ESCAPE '\'`.
9. **Rendas via `IncomeQuery`.** Novo método `extraEntries(ownerId, from, to, textPattern, after, limit)` devolvendo um `record ExtraIncomeSnapshot` (`id`, `amount`, `description`, `occurredOn`, `createdAt`), sem expor a entidade.
10. **Camadas.** `TimelineService` (classe, `@Service`, `@Transactional(readOnly = true)`) e `TimelineController` em `ledger.web`, ao lado do `HistoryController`. Sem interface/Impl. Dinheiro via `MoneyJson`.
11. **Canais.** Só API. Web, Android, desktop e MCP ficam fora; OpenAPI é regenerado pelo fluxo do ADR-0037.

## Risks / Trade-offs

- Merge em memória por requisição lê até `2 × (size + 1)` linhas; aceitável com `size ≤ 100`. Novas fontes (fechamento, recorrência) devem seguir o mesmo contrato keyset por fonte.
- Sem índice dedicado, a consulta keyset em `ledger_entry` usa os índices existentes de data/dono; medir antes de criar índice (fora do escopo).
- Editar uma data não é possível (`occurredAt` imutável), então a posição de um item no feed não muda entre páginas. Exclusão entre páginas apenas remove o item, sem deslocar os demais.
