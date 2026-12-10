# Tasks

## 1. Cliente de API

- [x] 1.1 Em `web/src/lib/api.ts`, estender `getTimeline(from, to, { cursor?, size?, types?, q? })`: `types` (lista) vira `types=A,B` só quando não vazia; `q` só quando não vazio. Teste primeiro em `api.timeline.test.ts`. Verificação: teste confirma `types` e `q` na URL quando informados, e a ausência deles quando vazios.

## 2. Regras dos filtros (TDD)

- [x] 2.1 Teste falhando e implementação de `parseTypes(raw)` em `timeline.ts`: descarta desconhecidos e duplicatas, devolve em ordem canônica de `TYPE_META`; e `serializeTypes`/alternância de um tipo (adiciona ou remove), devolvendo `undefined` quando vazio. Verificação: testes com `"FOO,INCOME"` → `["INCOME"]`, `"INCOME,EXPENSE"` → `["EXPENSE","INCOME"]`, só inválidos → vazio, alternar o último tipo → `undefined`.

## 3. HistoryPage

- [x] 3.1 Ler `types` da URL com `parseTypes` e incluí-lo no `navigate()`; vazio não vai à URL. Verificação: teste abre `/gastos?view=timeline&types=FOO,INCOME` e a consulta envia `types` "INCOME".
- [x] 3.2 Renderizar os seis chips de tipo (`TYPE_META`, `aria-pressed`, `role="group"`) só na visão timeline, fora de "Filtros"; acionar um chip alterna o tipo via `navigate`. Verificação: testes dos cenários Selecionar um tipo, Selecionar vários tipos e Desmarcar o último chip.
- [x] 3.3 Mostrar o campo de busca na timeline: o `<form>` passa a renderizar sempre, com a busca nas duas visões e os demais campos como hoje. Verificação: teste com `view=timeline` mostra a busca e não mostra verba, autor nem "Incluir excluídos"; testes existentes da Lista continuam passando.
- [x] 3.4 Adicionar o atalho "Hoje" (`from = to = today`) com `aria-pressed`, vencendo o empate com "Este mês"/"Últimos 7 dias". Verificação: testes do cenário Escolher Hoje nas duas visões e do dia 1 do mês.
- [x] 3.5 Passar `types`, `q`, `hasFilters` e `onClearFilters` a `TimelineView`; "Limpar filtros" remove só `types` e `q` e zera o campo de busca. Verificação: teste do cenário Limpar filtros mantém `from`/`to` e não altera verba/autor.

## 4. TimelineView

- [x] 4.1 Receber `types` e `q`, incluí-los na `key` do `TimelineFeed` e na chamada de `getTimeline`. Verificação: teste com duas páginas carregadas e troca de `types` mostra só a primeira página do resultado filtrado; resposta atrasada do filtro anterior é descartada.
- [x] 4.2 Estado vazio com filtro: com `items` vazio e `hasFilters`, mensagem "Nenhum evento com esses filtros" e "Limpar filtros"; sem filtro, o texto do período. Verificação: testes dos dois estados.
- [x] 4.3 CSS dos chips e da busca com tokens de tema claro/escuro e alvos de toque de 44px. Verificação: inspeção nos dois temas e em tela estreita. Conferido: chips e atalhos com 44px de altura; o campo de busca mede 40px (estilo já existente da Lista, não alterado nesta change).

## 5. Verificação final

- [x] 5.1 Teste de integração da página cobrindo busca com debounce (uma consulta por pausa), `q` compartilhado ao alternar para Lista e botão voltar restaurando `types`. Verificação: testes dos cenários Buscar com debounce, Busca é compartilhada com a Lista e Botão voltar restaura o filtro.
- [x] 5.2 Rodar as verificações do `README.md` para a web (lint, tipos, testes) e o teste de acessibilidade. Verificação: tudo verde, sem erro novo de tipos.
- [x] 5.3 `openspec validate add-timeline-filters --strict` sem erro. Verificação: saída de sucesso.
- [x] 5.4 Conferir manualmente `/gastos?view=timeline` nos temas claro e escuro e em tela estreita: chips, busca, atalho "Hoje" e vazio com filtro. Verificação: layout legível e sem sobreposição. Feito com API e Postgres locais descartáveis: chips multi-seleção, `types`/`q` na URL, busca com debounce, vazio com "Limpar filtros", "Hoje" e botão voltar funcionam; tema escuro e claro e a Lista conferidos em desktop; em 375px os chips quebram linha sem sobreposição. A página ultrapassa a largura em 375px (main com 567px), mas o mesmo ocorre em `/verbas`, então vem do `AppShell` e não desta change.
