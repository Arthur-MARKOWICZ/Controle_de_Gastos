# Tasks

## 1. Anúncios e plural (TDD)

- [x] 1.1 Teste falhando e implementação em `web/src/components/HistoryPage/timeline.ts` de `countLabel(n)` ("1 evento", "N eventos") e do texto de "nenhum evento encontrado". Verificação: testes em `timeline.test.ts` com 0, 1 e 5.
- [x] 1.2 Em `TimelineView.tsx`, região `aria-live="polite"` fora do `TimelineFeed` (classe visualmente oculta, reusando a existente se houver) e prop `onAnnounce` no feed: limpa ao montar, anuncia o total ao fim da primeira carga e "N eventos carregados" após "Carregar mais". Verificação: testes dos cenários Trocar filtro anuncia o resultado (mesma região antes e depois), Um evento no singular, Nenhum resultado anunciado e Carregar mais anuncia a quantidade.

## 2. CTA do vazio

- [x] 2.1 Prop opcional `onRegister` em `TimelineView`/`TimelineFeed`: botão "Registrar gasto" só no vazio sem filtro e só com a prop; `HistoryPage.tsx` passa `canRegister ? startRegister : undefined`. Verificação: testes dos cenários Vazio com ação de registrar (aciona o mesmo registro) e Vazio sem permissão de registrar; teste existente do vazio com filtro continua passando.

## 3. Foco e teclado

- [x] 3.1 Título `<h2>` com `tabIndex={-1}` e ref; em `loadMore`, se "Carregar mais" tinha o foco e a resposta traz `nextCursor` nulo, mover o foco ao título depois do render. Verificar antes se `Button` com `busy` fica `disabled` e, se perder o foco por isso, trocar por `aria-disabled`. Verificação: testes dos cenários Foco ao esgotar o feed e Foco permanece com mais páginas.
- [x] 3.2 Conferir `:focus-visible` nos chips, na busca e em `Button` e corrigir só o que faltar no CSS do módulo. Verificação: inspeção nos temas claro e escuro, anotada no PR.
- [x] 3.3 Testes por papel e nome acessível: botões "Carregar mais", "Tentar novamente", "Limpar filtros" e "Registrar gasto"; lista por dia com `list`, `listitem` e `h3`. Verificação: testes dos cenários Controles acessíveis por nome e Lista semântica.

## 4. Verificação final

- [x] 4.1 Rodar as verificações do `README.md` para a web (lint, tipos, testes). Verificação: tudo verde, sem erro novo de tipos.
- [x] 4.2 `openspec validate add-timeline-a11y-states --strict` sem erro. Verificação: saída de sucesso.
- [x] 4.3a Passada de teclado em `/gastos?view=timeline` (Tab, Shift+Tab, Enter, Espaço): trocar chip e busca, "Carregar mais" até o fim, erro com "Tentar novamente", vazio com e sem filtro. Verificação: lista de itens conferidos registrada na descrição do PR. Feita manualmente pelo autor (atestado no chat; itens detalhados vão na descrição do PR).
- [x] 4.3b Passada com leitor de tela (Orca) nos mesmos fluxos. Feita manualmente pelo autor humano (atestado no chat), registrada na descrição do PR.
