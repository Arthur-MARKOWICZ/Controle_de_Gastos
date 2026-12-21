# Tasks

## 1. ADR e documentos

- [x] 1.1 Escrever `docs/decisions/0039-cdb-pos-fixado-cdi-e-serie-do-cdi.md` (decisão, alternativas, `cdiPercent` em percentual vs `annualRate` decimal) e acrescentar nota de emenda no ADR-0034 apontando para ele; verificar que os links relativos abrem e que o 0034 deixa de listar o pós-fixado e a base de dias úteis como rejeitados sem ressalva
- [x] 1.2 Atualizar `docs/privacy/inventario-de-dados.md`: campos novos de `cdb_position` e linha de `cdi_rate_period` (compartilhado, sem titular, fora da exportação e da exclusão de conta); verificar que as duas linhas existem e batem com a migration da tarefa 2.1

## 2. Dados da série do CDI

- [x] 2.1 Regerar a lista de degraus do SGS 12 de 2023-01-01 até hoje, comparar com a tabela do `design.md` e criar `V30__add_cdi_rate_period_and_cdb_indexer.sql` com a tabela, o seed, as colunas novas de `cdb_position` e os `CHECK`s; verificar com teste de migration (Testcontainers) que existem os períodos esperados, que CDBs antigos ficam `PREFIXED` e que um `INSERT` incoerente (CDI com `annual_rate`) falha
- [x] 2.2 Escrever primeiro o teste do `BusinessDays` (feriados fixos, móveis, 20/11 só desde 2024) com a lista real de datas do BCB como fixture em `src/test/resources`, depois implementar o calendário; verificar que o teste de igualdade com os 993 dias passa

## 3. Estimativa do CDB CDI (domínio)

- [x] 3.1 TDD de `CdiRatePeriod`/consulta por data: dia dentro do período, dia da mudança, último período indo além do fim da série; verificar com testes unitários
- [x] 3.2 TDD de `CdbPosition` com indexador (`register` para `PREFIXED` e `CDI`, validações de `cdiPercent` e do início mínimo) e `estimatedValue(today, períodos)` com os cenários da spec ("10241.51", "10265.98", "10656.97", "10010.60", "10405.66", início hoje = principal); verificar que `CdbPositionTest` existente continua verde e que os novos cenários passam sem `double`
- [x] 3.3 Ajustar `CdbPositionService` e `PortfolioSummaryAssembler` para carregar os períodos uma vez por requisição e passar ao cálculo; verificar com testes de serviço e do resumo (item com `indexer`, `cdiPercent`, estimado e P&L; totais somam o CDB CDI)

## 4. API

- [x] 4.1 TDD de `CdbPositionController`: `indexer` opcional, campos do outro indexador, `cdiPercent` inválido, início antes da série, respostas com `indexer`/`annualRate`/`cdiPercent`; verificar com `CdbPositionApiIntegrationTest` (inclui 401, 404 de outro titular e participante de verba)
- [x] 4.2 Incluir `indexer`/`cdiPercent` no item do resumo e na exportação do titular (`TitularRightsService`); verificar com `PortfolioSummaryApiIntegrationTest` e `TitularRightsApiIntegrationTest` (exportação traz os campos, sem `estimatedValue`; exclusão da conta apaga o CDB e mantém `cdi_rate_period`)
- [x] 4.3 Regenerar `docs/api/openapi.yaml` (ADR-0037) e o tipo do MCP com `pnpm gen:api`; verificar `pnpm check:api` em `mcp/` e o teste de contrato do backend

## 5. Atualização diária pelo BCB

- [x] 5.1 TDD do `CdiRateRefresher` com `CdiRateProvider` falso: sem mudança não insere, mudança insere no primeiro dia do valor novo, dias perdidos não deslocam o início, duas mudanças viram dois períodos, repetir a rodada não duplica, falha e valor inválido não escrevem; verificar com os testes e que os logs só trazem contagens e códigos
- [x] 5.2 Implementar `BcbCdiRateProvider` (`RestClient`, `BigDecimal` do texto, descarte de não positivo, 503/timeout/corpo inválido viram falha) com teste de servidor HTTP falso; adicionar cron e URL em `application.yml` com padrões e desligar o job nos perfis de teste; verificar que a suíte `./gradlew test` não faz chamada de rede
- [x] 5.3 Verificar o Spring Modulith: o job e a porta ficam dentro de `investments` e nenhum módulo do orçamento passa a depender dele; `ModularityTest` verde

## 6. Web

- [x] 6.1 Atualizar `web/src/lib/api.ts` (tipos com `indexer` e `annualRate`/`cdiPercent` nulos, payload do cadastro) com testes em `api.investments.test.ts`; verificar `pnpm test`
- [x] 6.2 `CarteiraPage`: seletor de indexador (padrão prefixado), campo "% do CDI" ("110" → "110.00"), validação 0 a 300, rótulo "110% do CDI"/"Prefixado" no item, erro 400 do início anterior a 2023; cobrir os cenários de `ui-web/carteira` em `CarteiraPage.test.tsx`; verificar `pnpm test`, `pnpm lint` e conferir o formulário no navegador

## 7. Android

- [x] 7.1 Atualizar `InvestmentsContract.kt`, `AndroidApiGateway.kt` e `AndroidInvestmentsGatewayTest.kt` (campos nulos, envio de `indexer` e `cdiPercent` sem `annualRate`); verificar o teste do gateway
- [x] 7.2 `CarteiraScreen`: escolha de indexador no diálogo de cadastro, campo "% do CDI", validação e rótulo no item; cobrir os cenários de `ui-mobile/carteira` em `CarteiraScreenUiTest`; verificar `make mobile-check`

## 8. Fechamento

- [x] 8.1 Rodar `make check` (ou, sem Android SDK, `cd backend && ./gradlew check`, `cd web && pnpm test:coverage` e `pnpm lint`, `cd mcp && pnpm test`) e `openspec validate add-cdb-cdi-indexer --strict`; registrar o que não pôde ser executado
- [x] 8.2 Conferir manualmente na stack local: cadastrar um CDB 100% e outro 110% do CDI com início em 2026-09-17 e ver os estimados da spec na Carteira web; rodar `graphify update .` ao final

## Workflow follow-up

- Arquivar a change depois da revisão e do merge.
- Antes de produção, conferir os termos de uso do SGS/BCB, como o ADR-0035 pede para a brapi.
