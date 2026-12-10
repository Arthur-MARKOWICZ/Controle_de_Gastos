# Proposal

## Why

A API já expõe `GET /api/v1/timeline` (gastos, rendas extras e eventos de sistema/auditoria, paginado por cursor), mas a web só mostra a lista de gastos em `/gastos`. A pessoa não consegue acompanhar "o que aconteceu na conta" num feed único. Issue #123, sub-issue da #115.

## What Changes

- `HistoryPage` ganha um alternador **Lista · Linha do tempo** controlado por `?view=list|timeline` (padrão `list`).
- Nova visão Linha do tempo: itens agrupados por dia (Hoje/Ontem), cabeçalho do dia sticky com o total líquido, ícone, rótulo e cor por tipo, valor à direita.
- A visão usa o período já escolhido na página (`from`/`to`) e carrega mais itens por cursor ("Carregar mais"), com estados de carregando, vazio e erro.
- Cliente de API web ganha `getTimeline` e o tipo do item.
- `AppShell` passa a publicar a altura real da barra fixa do topo, em tela estreita, na variável CSS `--app-sticky-top`, para o cabeçalho de dia sticky não ficar coberto por ela. Sem mudança visível nas demais telas.
- A visão Lista permanece como está.

## Capabilities

### New Capabilities
- `ui-web/history-timeline`: visão Linha do tempo na página de histórico web (alternador, agrupamento por dia, total do dia, tipos, cursor, estados).

### Modified Capabilities

Nenhuma. `ui-web/expense-history` continua descrevendo a visão Lista sem mudança de requisito.

## Impact

- Web: `web/src/lib/api.ts`, `web/src/components/HistoryPage/` (alternador e novo componente da visão), `web/src/components/AppShell/` (variável `--app-sticky-top`), testes de componente e de acessibilidade.
- Backend e contrato da API: nenhuma mudança; consome `ledger/timeline` como já especificado.
- Sem ADR novo, sem cache, sem dependência nova. Sem conflito com ADR existente.

## Fora do escopo

- Chips de tipo, busca e atalhos de período específicos da timeline (sub-issue 4); a visão não oferece filtro por tipo, busca, verba, autor nem "incluir excluídos".
- Faixa de resumo Entradas/Saídas/Saldo (sub-issue 6).
- Item expansível com editar, excluir, revisões e links de origem (sub-issue 7).
- Android, desktop e MCP (sub-issue 8 cobre o Android depois).
- Anotações livres e alertas como tipos do feed.
