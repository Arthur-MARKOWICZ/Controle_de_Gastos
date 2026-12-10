# Proposal

## Why

A visão Linha do tempo da web (issue #123) mostra o feed inteiro do período, sem como isolar um tipo de evento, achar um item pelo texto ou pular para "hoje". A API já filtra por `types` e `q`, mas a web não os usa. Issue #124, sub-issue da #115.

## What Changes

- Chips de tipo com multi-seleção na visão Linha do tempo, um por tipo da API (Gasto, Renda extra, Recorrência confirmada, Gasto editado, Gasto excluído, Mês fechado), visíveis sem abrir "Filtros". Sem nenhum chip ativo vale "todos".
- Campo de busca por descrição, com debounce, visível na visão Linha do tempo e compartilhando o parâmetro `q` com a Lista.
- Novo atalho de período "Hoje" no grupo de atalhos da página (vale para as duas visões).
- Estado de filtros na URL (`types` separado por vírgula, `q`, `from`, `to`): compartilhável e com o botão voltar funcionando. Tipos desconhecidos em `types` são ignorados.
- Mudar `types`, `q` ou período recomeça o feed do primeiro item.
- Estado vazio com filtro ativo ("Nenhum evento com esses filtros") com ação "Limpar filtros".
- `getTimeline` do cliente web passa a aceitar `types` e `q`.
- Revisa o requisito que hoje proíbe busca e `types` na timeline. `author`, verba e "Incluir excluídos" continuam fora dela.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `ui-web/history-timeline`: o requisito "Timeline view scope on the page" deixa de proibir busca e `types`; entram requisitos para os chips de tipo, a busca com debounce, o atalho "Hoje", a persistência na URL e o vazio com filtro.

## Impact

- Web: `web/src/lib/api.ts` (`getTimeline`), `web/src/components/HistoryPage/HistoryPage.tsx` (chips, busca e "Hoje" na timeline, leitura de `types`), `TimelineView.tsx` (recebe `types`/`q`, `key` recomeça o feed, vazio com filtro), CSS do módulo e testes de componente.
- Backend e contrato da API: nenhuma mudança; usa `types` e `q` já especificados em `ledger/timeline`.
- Sem ADR novo, sem cache, sem dependência nova. Sem conflito com ADR existente.

## Fora do escopo

- Filtro por `author`, verba e "Incluir excluídos" na timeline.
- Faixa de resumo Entradas/Saídas/Saldo (sub-issue 6) e itens expansíveis com ações (sub-issue 7).
- Android, desktop e MCP.
- Chips agrupados (ex.: "Edições" juntando editado e excluído): cada chip é um tipo da API.
- Mudar o comportamento da busca da Lista, exceto compartilhar `q` com a timeline.
