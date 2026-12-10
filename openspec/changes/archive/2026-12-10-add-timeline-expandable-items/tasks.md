# Tasks

## 1. Base testável (TDD)

- [x] 1.1 Conferir em `web/src/lib/api.ts` e em `TimelineView.test.tsx` se `EXPENSE_EDITED` traz `envelopeId`, e registrar o resultado no PR. Verificação: decisão 3 do design confirmada ou ajustada.
- [x] 1.2 Teste falhando e implementação em `web/src/components/HistoryPage/timeline.ts` de `hasDisclosure(type)`, `monthOf(occurredAt)` e `toHistoryItem(item, envelope)` (monta o `HistoryItemDTO`, `null` sem verba ou sem `entryId`). Verificação: testes em `timeline.test.ts` para os seis tipos, mês "2026-11" e verba ausente.

## 2. Item expansível e ações

- [x] 2.1 Em `TimelineView.tsx`, botão de disclosure (`aria-expanded`, `aria-controls`, painel com id estável) só para `EXPENSE`, `RECURRING_CONFIRMED` e `EXPENSE_EDITED`, com detalhes; conjunto de ids expandidos no feed. Verificação: testes dos cenários Expandir um gasto e Itens sem expansão.
- [x] 2.2 Props `resolveEntry`, `onEdit`, `onDelete`, `onRevisions`: botões "Editar", "Excluir", "Alterações" só para dono; "Alterações" no `EXPENSE_EDITED`; sem verba, sem ações. Verificação: testes dos cenários Participante não vê ações, Verba desconhecida e Alterações a partir do evento de edição.
- [x] 2.3 Link "Abrir verba" (`next/link`) para `/verbas?month=AAAA-MM` em gasto e recorrência confirmada, para dono e participante. Verificação: teste do cenário Link com o mês do gasto.
- [x] 2.4 CSS do módulo: painel, ações e foco visível do botão de disclosure, nos temas claro e escuro. Verificação: inspeção anotada no PR.

## 3. Integração na página

- [x] 3.1 Em `HistoryPage.tsx`, passar `resolveEntry` (usando `envelopes`) e os handlers existentes (`startEdit`, abertura do `ConfirmDialog`, carga de revisões, hoje inline na lista; extrair para função reutilizada pela lista e pela timeline). Verificação: testes de página dos cenários Dono edita pelo feed, Excluir com desfazer e Ver alterações do gasto; os testes da lista continuam passando.
- [x] 3.2 `timelineRefresh` incrementado após editar e excluir com sucesso (não ao cancelar), passado ao feed e incluído na `key`; anúncio do resultado na região live. Verificação: testes dos cenários Edição aparece no topo, Exclusão aparece no topo e Cancelar não recarrega.
- [x] 3.3 Foco: voltar ao botão de disclosure ao fechar o diálogo, ou ao título se o botão sumiu. Verificação: testes dos cenários Foco volta ao item e Teclado.

## 4. Verificação final

- [x] 4.1 Rodar as verificações do `README.md` para a web (lint, tipos, testes). Verificação: tudo verde, sem erro novo de tipos.
- [x] 4.2 `openspec validate add-timeline-expandable-items --strict` sem erro. Verificação: saída de sucesso.
- [ ] 4.3 Passada manual em `/gastos?view=timeline` com teclado e leitor de tela: expandir, editar, excluir com desfazer, alterações, "Abrir verba". Verificação: lista de itens conferidos na descrição do PR (feita pelo autor humano).
