# Design

## Context

`HistoryPage` é dona do estado e dos diálogos de edição, exclusão (`ConfirmDialog` + "Desfazer") e revisões, todos tipados em `HistoryItemDTO` (`entry`, `envelopeName`, `purpose`, `role`). `TimelineView` só recebe filtros e renderiza `<li>` estáticos; `TimelineFeed` remonta por `key` (`from|to|types|q`). O backend não tem `GET /ledger/entries/{id}`: só `PATCH`, `DELETE` e `GET .../revisions`. A lista de verbas (`envelopes`, com `role`, `name`, `purpose`) já está carregada na página. A ação da lista só aparece para `role === "OWNER"`. Ver proposal.md para motivação e fora de escopo.

Canais: só web muda. API, Android, desktop e MCP não mudam.

## Goals / Non-Goals

**Goals:**
- Reusar os diálogos e handlers existentes; nenhum diálogo novo.
- Nenhuma chamada nova de API nem mudança de contrato.

**Non-Goals:**
- Links para renda e fechamento (sem rota); deep-link de verba; endpoint de entrada por id.

## Decisions

1. **Montar o `HistoryItemDTO` no cliente, sem buscar.** O formulário de edição precisa de `envelopeId`, valor e descrição, e o desfazer da exclusão precisa de `envelopeId`, valor, data, descrição e `kind`; o item da timeline traz tudo isso (`kind` é `EXPENSE` para gasto e recorrência confirmada, como o desfazer da lista já assume). `envelopeName`, `purpose` e `role` saem da lista `envelopes` da página, por `envelopeId`. Alternativas: `GET` de entrada (não existe; criar exigiria contrato e backend), enriquecer a timeline com `envelopeName`/`role` (muda a API de outra capability). Se a verba não for encontrada, não há ações.
2. **`HistoryPage` passa `resolveEntry(item): HistoryItemDTO | null` e os callbacks `onEdit`, `onDelete`, `onRevisions` a `TimelineView`.** O `TimelineView` continua sem conhecer `envelopes`; `resolveEntry` devolve `null` quando a verba é desconhecida. Papel de dono decide as ações dentro do item resolvido (`role === "OWNER"`). A montagem fica numa função pura em `timeline.ts`, testável sem DOM.
3. **Revisões do `EXPENSE_EDITED`.** O evento traz `entryId`; o diálogo de revisões usa `entryId` e o título "Alterações" (sem verba quando `envelopeId` não vier no evento). Se vier `envelopeId` e a verba for conhecida, o botão só aparece para dono; sem verba conhecida, aparece e a API decide (o diálogo já mostra erro). Verificar na primeira tarefa se o evento traz `envelopeId`.
4. **Disclosure por botão dentro do `<li>`**, com `aria-expanded`, `aria-controls` e painel com `id` derivado do `item.id`. O estado expandido é um `Set` de ids no `TimelineFeed`; sobrevive a "Carregar mais" e some quando o feed remonta. Alternativa: `<details>`; descartada porque o conteúdo do painel tem controles e o foco/anúncio ficam mais previsíveis com `aria-expanded`.
5. **Recarregar remontando o feed.** `HistoryPage` guarda `timelineRefresh` (inteiro) incluído na `key` do `TimelineFeed` via prop; incrementar recarrega a primeira página e o resumo (eles vêm da mesma chamada). Trade-off: perde páginas já carregadas e itens expandidos; aceito, já que o evento novo fica no topo. Alternativa: refetch da primeira página mantendo o estado; descartada por mais código e risco de duplicar com cursor.
6. **Link com `next/link`** para `/verbas?month=AAAA-MM`, mês vindo de `occurredAt` (helper puro, já há utilitários de data em `lib/dates`).
7. **Foco ao fechar diálogo.** `HistoryPage` guarda uma ref para o botão de disclosure que originou a ação e chama `focus()` ao fechar o diálogo; se o botão sumiu (feed remontou após salvar), o foco vai ao título da visão, como já ocorre no esgotamento do feed.

## Risks / Trade-offs

- [`envelopes` ainda carregando ou falhou] → `resolveEntry` devolve `null`: sem ações, só detalhes e link; nada quebra.
- [Remontar o feed perde o contexto de leitura] → Aceito; o evento novo fica no topo e o resultado é anunciado.
- [Item montado no cliente pode divergir do gasto real (ex.: editado em outro aparelho)] → A API valida na edição e na exclusão; falha mostra o erro da página.
- [Evento `EXPENSE_EDITED` pode não trazer `envelopeId`] → Decisão 3; verificado na tarefa 1.1.
