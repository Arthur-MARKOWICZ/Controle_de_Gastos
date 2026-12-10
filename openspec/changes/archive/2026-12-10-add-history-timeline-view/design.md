# Design

## Context

Backend e spec `ledger/timeline` já entregam o feed (cursor, tipos, autorização, eventos de sistema). `HistoryPage` (web) é um componente grande que guarda o estado de filtros na URL e tem seu próprio carregamento paginado por `page`. O período (`from`/`to`) e os atalhos já existem. Ver proposal.md para motivação e fora de escopo.

Canais: só web muda. API, Android, desktop e MCP não mudam.

## Goals / Non-Goals

**Goals:**
- Visão Linha do tempo isolada da lista, sem risco de regressão para ela.
- Reuso de `PageHeader`, `Notice`, `Button`, `formatBRL`, `formatDateLabel` e tokens de tema claro/escuro.

**Non-Goals:**
- Filtros de tipo/busca, resumo do período, ações por item (sub-issues seguintes).
- Estado compartilhado entre as duas visões além do período.

## Decisions

1. **Componente próprio `TimelineView` recebendo `from`/`to` e `onSessionError`-equivalente da página.** A `HistoryPage` só renderiza o alternador e escolhe qual visão montar. Isso evita crescer o componente de 759 linhas e mantém o carregamento da lista intocado. Alternativa: estender o `load` existente; descartada por misturar paginação por `page` com cursor.
2. **`view` na URL via `searchParams`, como `from`/`to`.** Valor diferente de `timeline` cai em `list`. O alternador usa o mesmo padrão de botões com `aria-pressed` dos atalhos de período.
3. **Cursor em estado local do `TimelineView`.** Itens e `nextCursor` ficam em estado; a chave `(from, to)` reinicia a lista. Descarta resposta atrasada de um período anterior (ignora resultado se o período mudou). "Carregar mais" não vai para a URL, porque o cursor é opaco e de curta vida.
4. **Total do dia calculado no cliente com os itens carregados.** `INCOME` +, `EXPENSE` e `RECURRING_CONFIRMED` −; demais tipos fora. Soma em centavos inteiros convertidos de string decimal só para somar, sem `number` de ponto flutuante: usar o helper existente de `money.ts` se servir, ou somar em BigInt de centavos e formatar com `formatBRL`. Alternativa: o backend devolver o total do dia; descartada porque exigiria mudar o contrato.
5. **Mapa tipo → rótulo, ícone e tom em uma tabela constante.** Cores via variáveis de tema existentes; coral só para excluído. Tipo sempre com rótulo textual.
6. **`amount` do cliente é `{ amount: string; currency }` (`MoneyDTO`) e opcional.** `MONTH_CLOSING` não traz valor. O tipo do item reflete isso para o compilador forçar o tratamento.
7. **Offset do cabeçalho sticky vem de uma medição, não de um valor fixo.** Abaixo de `64rem` a barra do `AppShell` é fixa no topo e sua altura varia (121px em 822px de largura, pois quebra em duas linhas, e muda quando botões aparecem). O `AppShell` observa a própria barra com `ResizeObserver` e grava `--app-sticky-top` (px em tela estreita, `0px` no desktop); `.dayHeader` usa `top: var(--app-sticky-top, 0px)`. O `matchMedia` usa o mesmo breakpoint `64rem` do CSS da sidebar. Alternativa: `top: 4rem` fixo; descartada porque ficava errada quando a barra quebra em duas linhas. Sem `ResizeObserver` (jsdom) o efeito não faz nada e o fallback é `0px`.

## Risks / Trade-offs

- [Dia que atravessa duas páginas mostra total parcial até carregar a seguinte] → Aceito nesta issue; o total só considera itens carregados. O resumo do período (sub-issue 6) resolve de vez.
- [Respostas fora de ordem ao trocar o período rápido] → Ignorar resposta cuja chave de período não é mais a atual.
- [Sem filtro por tipo, edições e exclusões podem poluir o feed] → Aceito; chips entram na sub-issue 4.
- [Parâmetros `q`, `author`, `envelopeId` na URL ficam inertes na timeline] → Não são enviados; voltar para "Lista" os restaura.
- [Mudança global no `AppShell` afeta todas as telas] → Só grava uma variável CSS que nenhuma outra tela lê; coberta por teste unitário. A atualização ao vivo do `ResizeObserver` não foi vista no navegador (painel oculto na conferência); revisar manualmente ao abrir o PR.
- [Se a altura da barra ou o breakpoint `64rem` mudarem no `AppShell`] → A variável acompanha a altura medida; o breakpoint precisa continuar igual ao do CSS da sidebar.

## Open Questions

- Rótulo exato do vazio e do botão ("Carregar mais") pode ser ajustado na implementação sem mudar specs.
