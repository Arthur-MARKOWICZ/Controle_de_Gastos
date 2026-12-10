# Proposal

## Why

A visão Linha do tempo da web (issues #123 a #126) só lista eventos: para editar, excluir ou ver as alterações de um gasto a pessoa precisa voltar à lista. Issue #127, sub-issue da #115: o protótipo prevê abrir o item no próprio feed, com as ações e o caminho para a origem.

## What Changes

- Itens de gasto (`EXPENSE`), recorrência confirmada (`RECURRING_CONFIRMED`) e gasto editado (`EXPENSE_EDITED`) viram expansíveis: botão de disclosure com `aria-expanded` e `aria-controls`.
- Gasto e recorrência confirmada, de verba em que a pessoa é dona: "Editar", "Excluir" e "Alterações", reusando o diálogo de edição, a confirmação de exclusão (com "Desfazer") e o diálogo de revisões da página. Participante vê só os detalhes e o link.
- Gasto editado: "Alterações" do gasto de origem.
- Gasto e recorrência confirmada trazem o link "Abrir verba" para `/verbas?month=AAAA-MM` do mês do gasto.
- Após editar ou excluir, o feed e o resumo do período recarregam e o novo evento aparece no topo.
- Sem mudança de backend: o `GET /ledger/entries/{id}` não existe, então os diálogos recebem um item montado a partir do evento e da lista de verbas já carregada na página.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `ui-web/history-timeline`: novos requisitos de item expansível, ações de gasto, link para a verba e atualização do feed após ações.

## Impact

- Web: `web/src/components/HistoryPage/TimelineView.tsx` (disclosure, ações, link), `timeline.ts` (helpers puros), `HistoryPage.tsx` (resolve o item, abre os diálogos existentes e recarrega o feed), CSS do módulo e testes de componente.
- Backend e contrato da API: nenhuma mudança. Sem ADR novo, sem cache, sem dependência nova. Sem conflito com ADR existente.

## Fora do escopo

- Link "abrir" para renda extra e fechamento do mês: não há rota própria (painel e assistente vivem dentro do Dashboard); ficam para uma issue com deep-link.
- Ação em `EXPENSE_DELETED`, `INCOME` e `MONTH_CLOSING`: continuam como linhas estáticas.
- Deep-link para uma verba específica em `/verbas`.
- Endpoint `GET /ledger/entries/{id}` e enriquecimento do contrato da timeline.
- Android, desktop e MCP.
