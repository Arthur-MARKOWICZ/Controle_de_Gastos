# Proposal

## Why

A linha do tempo unificada (issue #115) já existe na API (`GET /api/v1/timeline`, com gastos, rendas extras e eventos de sistema) e na web, mas o app Android só mostra a lista de gastos do `HistoryScreen`. Quem usa o celular não vê rendas extras nem edições, exclusões, recorrências confirmadas e fechamentos de mês. A dependência da issue #128 (endpoint e eventos de sistema, #121 e #122) está entregue.

## What Changes

- Alternador **Lista · Linha do tempo** no `HistoryScreen`; a lista atual permanece intacta.
- Novo `TimelineController` no `commonMain`: carrega o feed do período em uso, pagina por **cursor** ("Carregar mais") sem duplicar itens e expõe estados de carregando, conteúdo, vazio e erro.
- Agrupamento por dia (Hoje/Ontem), total do dia com sinal e rótulo/ícone por tipo, em funções puras testáveis no `commonTest`, ao lado de `groupHistoryByDay`.
- Novo método `loadTimeline` em `LedgerGateway`, implementado no `AndroidApiGateway`, no gateway padrão "indisponível" e nos gateways de teste.
- O gateway já aceita `types` e `q` na chamada, mas a v1 não expõe UI para eles.

Fora do escopo (follow-ups): chips de tipo, resumo do período (Entradas, Saídas, Saldo — o `totals` da primeira página é ignorado), busca, item expansível com links de origem (equivalentes às issues web #124, #126 e #127), filtro de autor e exportação CSV (#129). Nenhuma mudança de backend, web, MCP ou desktop. iOS compartilha o `commonMain` e herda a tela, mas não é validado (sem macOS/Xcode; ADR 0004).

ADRs: 0004 (KMP Android primeiro) restringe a validação; nenhum ADR precisa ser atualizado. Sem cache, filas ou microserviços.

## Capabilities

### New Capabilities
- `ui-mobile/timeline`: visão Linha do tempo no histórico do app móvel (alternador, agrupamento por dia, paginação por cursor, estados e acessibilidade).

### Modified Capabilities

## Impact

- `mobile/shared/src/commonMain`: `LedgerContract.kt`, `Gateways.kt`, novo `TimelineController.kt`, `HistoryScreen.kt` (alternador e `TimelineView`).
- `mobile/androidApp`: `AndroidApiGateway.kt` (chamada ao endpoint e DTOs).
- Testes: `commonTest` (controller e agrupamento), `jvmTest` (UI do `HistoryScreen`), fakes de `LedgerGateway` existentes.
- API consumida sem alteração: `ledger/timeline`.
