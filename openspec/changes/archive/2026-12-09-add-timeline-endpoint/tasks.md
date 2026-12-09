# Tasks

## 1. Renda extra: leitura keyset em `income`

- [x] 1.1 Teste de `IncomeQuery.extraEntries`: período, `deletedAt`, texto, cursor estritamente posterior, limite e isolamento por titular (falha primeiro)
- [x] 1.2 Query keyset em `IncomeEntryRepository`, `record ExtraIncomeSnapshot` e método `extraEntries` em `IncomeQuery`

## 2. Gastos: leitura keyset em `ledger`

- [x] 2.1 Teste de repositório: gastos ativos visíveis (dono/participante), filtros de texto e autor, cursor com empate de data e `createdAt`, ordem por `id` sem sinal (falha primeiro)
- [x] 2.2 Query keyset `findTimeline` em `LedgerEntryRepository` reaproveitando `HistoryFilter`

## 3. `TimelineService` e contrato

- [x] 3.1 Teste do serviço: merge ordenado de gastos e rendas, empate total, `types`, `author`, `nextCursor` nulo no fim, percorrer 5 itens com size 2 sem duplicar nem perder, item novo entre páginas, cursor inválido, size fora de 1..100, período inválido (falha primeiro)
- [x] 3.2 `enum TimelineType`, `record TimelineEvent` e `TimelineService` concreto; extrair a normalização de `q` do `LedgerService` para reuso
- [x] 3.3 Teste de autorização: participante sem renda do titular, terceiro com lista vazia, usuário sem sessão com 401

## 4. Endpoint

- [x] 4.1 Teste de controller/integração de `GET /api/v1/timeline` (200, 400 para `types`/`author`/`q`/`cursor`/`size`, ausência de `page`, valores em string decimal)
- [x] 4.2 `TimelineController` em `ledger.web` com resposta `items` + `nextCursor`
- [x] 4.3 Regenerar o contrato OpenAPI conforme o ADR-0037 e rodar `ModularityTest`

## 5. Fechamento

- [x] 5.1 Rodar as verificações do README.md (backend) e `graphify update .`
