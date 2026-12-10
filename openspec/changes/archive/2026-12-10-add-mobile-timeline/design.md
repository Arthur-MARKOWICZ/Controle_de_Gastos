# Design

## Context

O `HistoryController` do `commonMain` pagina a lista de gastos por número de página, mantém `from`/`to` e alimenta o `HistoryScreen` (Compose Multiplatform). A API de linha do tempo (`ledger/timeline`) pagina por cursor opaco, devolve seis tipos de item e, só na primeira página, `totals`. Dinheiro chega como string decimal e nunca vira `Double`. Ver proposal.md para motivação e escopo.

## Goals / Non-Goals

**Goals:**
- Regras de agrupamento, total do dia, sinais e paginação em Kotlin puro no `commonMain`, testadas no `commonTest` (TDD).
- Reusar o período do `HistoryController` sem duplicar a navegação de mês.

**Non-Goals:**
- UI para `types`, `q` e `author`; uso de `totals`; item expansível; mudanças em backend ou nos demais canais.

## Decisions

1. **`TimelineController` separado do `HistoryController`.** O feed usa cursor, mistura seis tipos e não compartilha filtros com a lista; estender o controller de lista misturaria dois modelos de paginação. Alternativa descartada: adicionar um modo ao `HistoryController` (estado condicional em quase todo método).
2. **Período vem do `HistoryController`.** O `HistoryScreen` chama `timeline.load(from, to)` ao entrar na visão e a cada mudança de período; o `TimelineController` não conhece mês nem presets. Alternativa: duplicar a navegação de mês na visão nova, o que divergiria da lista.
3. **Estado como sealed interface** (`Loading`, `Content(items, nextCursor, loadingMore, loadMoreError)`, `Empty`, `Error`), no estilo de `HistoryState`. Falha ao carregar mais mantém `items`.
4. **Deduplicação por `id`** ao anexar a página seguinte, como defesa em profundidade; o cursor já garante a ordem. O agrupamento roda sobre a lista inteira acumulada, o que mantém o dia como grupo único.
5. **Funções puras** `groupTimelineByDay`, `timelineDayTotal` e `timelineTypeMeta` (rótulo, ícone, sinal), `internal`, espelhando `TYPE_META`/`dayTotal` da web e usando `formatHistoryDayHeading` para Hoje/Ontem. Soma em centavos inteiros (`Long`) a partir da string decimal; sinal `+`/`−` (U+2212) no texto. Alternativa descartada: somar com `Double`, proibido para dinheiro.
6. **Contrato do gateway:** `loadTimeline(from, to, types, q, cursor, size)` devolve `TimelinePageView(items, nextCursor)`; `totals` é ignorado na v1. Tipo desconhecido vindo da API vira item genérico com rótulo "Evento" para o app não quebrar com tipos futuros.
7. **Alternador** como `SingleChoiceSegmentedButtonRow` com rótulos de texto; a escolha vive no estado da tela e não persiste entre sessões.
8. **Canais:** só Android/KMP. iOS recebe a mesma tela por compartilhar `commonMain` e não é validado. API, web, MCP e desktop não mudam.

## Risks / Trade-offs

- [Fakes de `LedgerGateway` espalhados nos testes quebram ao ganhar método novo] → dar implementação padrão "indisponível" em `Gateways.kt` e só sobrescrever onde o teste precisa.
- [Total do dia reflete só as páginas carregadas] → parcial até "Carregar mais" acabar; aceito na v1 (a web tem o mesmo comportamento) e anotado no código com `shortcut:`.
- [Lista longa numa `LazyColumn` já usada pela lista de gastos] → chaves estáveis por `id`; `stickyHeader` só se não afetar o layout atual.
