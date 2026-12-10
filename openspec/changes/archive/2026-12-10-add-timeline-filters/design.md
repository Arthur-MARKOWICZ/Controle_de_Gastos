# Design

## Context

A `HistoryPage` já guarda `from`, `to`, `q` e `view` na URL via `searchParams`, escreve tudo com `navigate()` (`router.push`) e tem a busca com debounce (`changeSearch`, `SEARCH_DEBOUNCE_MS`). Hoje a busca e o formulário só aparecem na Lista, e `TimelineView` recebe apenas `from`/`to`. O backend (`ledger/timeline`) já aceita `types` e `q`. Ver proposal.md para motivação e fora de escopo.

Canais: só web muda. API, Android, desktop e MCP não mudam.

## Goals / Non-Goals

**Goals:**
- Reaproveitar `navigate()`, a busca com debounce e o estilo `periodChip` com `aria-pressed`, sem novo componente de filtro genérico.
- Lista inalterada, exceto pelo atalho "Hoje" e por compartilhar `q`.

**Non-Goals:**
- Filtro por autor, verba ou "Incluir excluídos" na timeline.
- Estado de filtro fora da URL.

## Decisions

1. **O estado dos filtros vive na `HistoryPage`, lido da URL, e desce como props para `TimelineView`.** A página já é dona de `from`/`to`/`q` e do `navigate()`. `TimelineView` passa a receber `types` e `q` e deixa de saber de URL. Alternativa: `TimelineView` ler `useSearchParams`; descartada por duplicar a leitura e dificultar testes isolados.
2. **`types` na URL é a lista de tipos válidos separada por vírgula, em ordem canônica de `TYPE_META`.** Parse descarta valores desconhecidos e duplicatas; lista vazia some da URL. Ordem canônica deixa a URL estável (`types=EXPENSE,INCOME` e `INCOME,EXPENSE` viram a mesma). Alternativa: preservar a ordem de clique; descartada por gerar URLs diferentes para o mesmo filtro.
3. **Chips reutilizam `periodChip`/`periodChipActive` com `aria-pressed`**, num `role="group"` com `aria-label="Tipos de evento"`. Rótulos vêm de `TYPE_META`, a mesma fonte dos itens, então não divergem.
4. **Busca: o campo da Lista passa a aparecer também na timeline.** O `<form>` hoje só renderiza `(isList || showFilters)`; passa a renderizar sempre, com busca sempre visível nas duas visões e os demais campos (datas, verba, autor, excluídos) como hoje, atrás de "Filtros"/`isList`. Debounce, `maxLength=140` e `applySearch` ficam como estão. `q` continua sendo um só parâmetro compartilhado entre as visões.
5. **`navigate()` ganha `types`.** Entra no objeto `merged` como `q`; valor vazio não vai à URL. Cada mudança de chip, busca ou período usa `router.push`, como o resto da página, então voltar restaura o estado. A digitação só gera uma entrada por pausa do debounce.
6. **`TimelineFeed` troca a `key` para `from|to|types|q`.** O remonte recomeça do primeiro item e descarta resposta atrasada, mecanismo que o feed já usa para o período. `getTimeline(from, to, { types?, q?, cursor?, size? })` envia `types` só quando há tipos e `q` só quando não vazio; o cursor continua vindo apenas de "Carregar mais".
7. **"Hoje" é um atalho a mais em `periodPreset`.** `from = to = today`. Quando "Hoje" empata com outro atalho (dia 1 do mês, "Este mês" com `to` = hoje), "Hoje" vence na marcação ativa. A lógica fica na página e vale para as duas visões, sem ramificar por visão.
8. **Vazio com filtro vive no `TimelineFeed`.** Recebe `hasFilters` e `onClearFilters`; com `items` vazio e `hasFilters`, mostra a mensagem de filtro e "Limpar filtros" (que chama `navigate({ types: undefined, q: undefined })` e zera `searchText`, sem tocar em verba/autor da Lista). Sem filtro mantém o texto do período.

## Risks / Trade-offs

- [Digitar na busca com `push` enche o histórico do navegador] → O debounce de 400 ms limita a uma entrada por pausa e a Lista já se comporta assim.
- [Total do dia com filtro de tipo soma só os itens filtrados] → Aceito: o cabeçalho reflete o que está na tela; o resumo do período (sub-issue 6) traz os totais reais.
- [`types` ignorado quando todos os valores são inválidos pode surpreender] → Cai em "todos", que é o padrão seguro e igual ao backend sem `types`.
- [Form passa a renderizar sempre] → Em tela estreita ocupa uma linha a mais na timeline; conferir o layout e manter o alvo de toque de 44px.
- [`q` compartilhado: buscar na timeline filtra a Lista ao voltar] → Intencional e coberto por cenário da spec.
