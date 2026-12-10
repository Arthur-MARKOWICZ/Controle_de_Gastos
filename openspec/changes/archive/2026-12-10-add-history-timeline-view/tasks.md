# Tasks

## 1. Cliente de API

- [x] 1.1 Em `web/src/lib/api.ts`, adicionar `TimelineItemDTO` (`id`, `type` com os seis valores, `occurredAt`, `createdAt`, `amount?`, `description`, `envelopeId?`, `authorId?`, `entryId?`, `summary?`), `TimelinePageDTO` e `getTimeline(from, to, { cursor?, size? })`. Verificação: teste do cliente confirma a URL `/api/v1/timeline` com `from`, `to`, `cursor` quando houver, e nenhum `page`, `types`, `q` ou `author`.

## 2. Regras da visão (TDD)

- [x] 2.1 Teste falhando e implementação do agrupamento por dia preservando a ordem da API e juntando itens do mesmo `occurredAt` entre páginas. Verificação: teste unitário cobre dia que atravessa duas páginas.
- [x] 2.2 Teste falhando e implementação do total do dia (`INCOME` +, `EXPENSE`/`RECURRING_CONFIRMED` −, demais fora, "—" sem itens contáveis), sem ponto flutuante. Verificação: testes com "86.40", "34.50", "200.00" → "+ R$ 79,10", só auditoria → "—", recorrência → "− R$ 119,90".
- [x] 2.3 Tabela de tipo → rótulo, ícone e tom, com os seis rótulos da spec. Verificação: teste renderiza cada tipo e acha o rótulo por texto.

## 3. Componente `TimelineView`

- [x] 3.1 Criar `TimelineView` com carga inicial por `from`/`to`, descarte de resposta atrasada e reinício ao mudar o período. Verificação: teste com período trocado durante a requisição mostra só o resultado do período atual.
- [x] 3.2 Renderizar lista semântica por dia com cabeçalho sticky ("Hoje · …", "Ontem · …"), total do dia, item com ícone, rótulo, descrição, `summary` e valor à direita com `formatBRL`; `MONTH_CLOSING` sem "R$". Verificação: testes dos cenários de Event type labels, Event amounts e Day total.
- [x] 3.3 "Carregar mais" por `nextCursor` acrescentando sem duplicar, oculto quando nulo. Verificação: teste confirma a chamada com `cursor` e a ausência do botão ao fim.
- [x] 3.4 Estados: `role="status"` ao carregar, vazio, erro com "Tentar novamente" na primeira carga e erro ao carregar mais preservando os itens. Verificação: um teste por estado.
- [x] 3.5 CSS em módulo com tokens de tema claro/escuro, cabeçalho sticky e alvos de toque de 44px. Verificação: inspeção nos dois temas e teste de acessibilidade sem violação.

## 4. HistoryPage

- [x] 4.1 Ler `view` da URL (`timeline` ou `list`, padrão `list`) e renderizar o alternador com `aria-pressed`, mantendo `from`/`to`. Verificação: testes dos quatro cenários de History view switcher.
- [x] 4.2 Na visão timeline, esconder busca, verba, autor e "Incluir excluídos", manter atalhos de período e datas; na lista, nada muda. Verificação: teste com `view=timeline&q=farmácia` não mostra a busca nem envia `q`; testes existentes da `HistoryPage` continuam passando.

## 5. Verificação final

- [x] 5.1 Rodar as verificações do `README.md` para a web (lint, tipos, testes) e o teste de acessibilidade. Verificação: tudo verde.
- [x] 5.2 `openspec validate add-history-timeline-view --strict` sem erro. Verificação: saída de sucesso.
- [x] 5.3 Conferir manualmente `/gastos?view=timeline` no tema claro e escuro e em tela estreita. Verificação: cabeçalho sticky, valores à direita e rótulos legíveis. Feito com API e banco locais de teste: grupos, totais, rótulos, valores e a ausência da faixa vazia de filtros conferidos nos dois temas em 822px. Não validado ao vivo: rolagem do cabeçalho sticky e atualização da variável `--app-sticky-top` (painel do navegador oculto, sem frames); cobertos só por teste unitário em `AppShell.test.tsx`.
