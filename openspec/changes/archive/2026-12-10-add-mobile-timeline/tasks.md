# Tasks

## 1. Contrato e gateway

- [x] 1.1 Adicionar `TimelineItemView`, `TimelinePageView` e `loadTimeline` em `LedgerContract.kt`, com implementação "indisponível" em `Gateways.kt`; verificação: o módulo `shared` compila e os fakes existentes de `LedgerGateway` continuam compilando.
- [x] 1.2 Implementar `loadTimeline` no `AndroidApiGateway` (query `from`, `to`, `types`, `q`, `cursor`, `size`; valores monetários sem `Double`); verificação: teste de parsing com resposta de exemplo (gasto, renda, `MONTH_CLOSING` sem `amount`, tipo desconhecido) ou, se o gateway não tiver teste, compilação do módulo `androidApp`.

## 2. Regras puras (TDD)

- [x] 2.1 Teste falhando e depois `groupTimelineByDay` com cabeçalhos Hoje/Ontem via `formatHistoryDayHeading`; verificação: cenários "Cabeçalhos Hoje e Ontem" e agrupamento por dia no `commonTest`.
- [x] 2.2 Teste falhando e depois `timelineDayTotal` e `timelineTypeMeta` (sinais, "—", centavos inteiros, tipo desconhecido); verificação: cenários "Total do dia com gasto e renda" e "Dia só com eventos de sistema".

## 3. TimelineController (TDD)

- [x] 3.1 Teste falhando e depois `TimelineController.load(from, to)` com estados `Loading`, `Content`, `Empty` e `Error`; verificação: testes de primeira carga, vazio, falha e sessão expirada (401) no `commonTest`.
- [x] 3.2 Teste falhando e depois `loadMore()` por cursor com deduplicação por `id`, fim em `nextCursor` nulo, falha preservando itens e bloqueio de clique duplo; verificação: cenários "Carregar mais sem duplicar o dia" e "Falha ao carregar mais preserva o que já foi lido".
- [x] 3.3 Trocar de período descarta cursor e itens (`load` reinicia); verificação: teste no `commonTest` com dois períodos em sequência.

## 4. Interface

- [x] 4.1 Alternador Lista · Linha do tempo no `HistoryScreen`, mantendo a lista como padrão e o período compartilhado; verificação: teste de UI no `jvmTest` alterna e recarrega o feed ao mudar de mês.
- [x] 4.2 `TimelineView` em Compose: cabeçalho de dia com total, item com rótulo, ícone decorativo, descrição/resumo e valor com sinal, "Carregar mais", carregando, vazio ("Nenhum evento neste período.") e erro com "Tentar de novo"; verificação: testes de UI no `jvmTest` cobrindo apresentação e estados, com texto acessível para tipo e sinal.
- [x] 4.3 Ligar a sessão expirada da linha do tempo ao `onSessionExpired` existente; verificação: teste de UI com gateway que lança 401.

## 5. Fechamento

- [x] 5.1 Rodar as verificações do README para o módulo mobile (testes `commonTest` e `jvmTest`, build Android) e atualizar o mapa com `bash ~/.claude/skills/token/scripts/token.sh update .`; verificação: tudo verde, sem alegar teste em iOS.
