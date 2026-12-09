# Tasks

## 1. ADR e dados

- [x] 1.1 Escrever `docs/decisions/0038-rendas-extras-por-competencia.md` (decisões 1–7 do design, alternativas, consequências) e listar `income_entry` em `docs/privacy/inventario-de-dados.md`. Verificação: ADR revisável e linkado nas specs.
- [x] 1.2 Migração `V26__create_income_entry.sql` (tabela, CHECK amount > 0, FK com cascade, índice parcial). Verificação: teste de integração sobe o Flyway e insere/consulta uma linha.

## 2. Domínio e serviço do módulo `income` (TDD)

- [x] 2.1 Teste falhando e depois `IncomeEntry` (valor > 0, descrição não vazia ≤ 120, competência derivada da data, remoção lógica idempotente). Verificação: `IncomeEntryTest` verde.
- [x] 2.2 Teste falhando e depois `IncomeEntryRepository` + `IncomeEntryService` (registrar, listar por mês com total, remover, filtro por dono, 404 de outro dono). Verificação: `IncomeEntryServiceTest` verde, incluindo terceiro e removido.
- [x] 2.3 Teste falhando e depois `IncomeQuery.extraTotal(owner, month)`. Verificação: teste cobre mês sem extras, vários extras e removido.
- [x] 2.4 `IncomeEntryController` em `/api/v1/income/extra` (POST, GET, DELETE) com validação e `problem+json`. Verificação: `IncomeExtraApiIntegrationTest` cobre 201, 400, 401, 404 e `no-store`.

## 3. Consumo em `ledger` (TDD)

- [x] 3.1 Teste falhando e depois `LedgerController.summary` com `unallocated = renda + extras − allocated` (inclui mês sem renda fixa). Verificação: teste da API de resumo verde.
- [x] 3.2 Teste falhando e depois `LedgerService.historySummary` somando extras por mês do intervalo. Verificação: cenário "5800.00" verde.
- [x] 3.3 Teste falhando e depois `MonthClosingService` (`UNALLOCATED_INCOME` e `summary.income` com extras). Verificação: cenário "900.00" verde.
- [x] 3.4 Teste de regressão: extras não elevam o teto da soma-base nem alteram o carry de `LIMIT`/`FIXED`. Verificação: teste verde sem mudar `IncomeChangeConstraint`.

## 4. Contrato

- [x] 4.1 Atualizar `docs/api/openapi.yaml` e regenerar os tipos dos clientes e do MCP. Verificação: checagens de contrato e de tipos do MCP/desktop/web passam.

## 5. Clientes

- [x] 5.1 Web: registrar, listar e remover com confirmação, estado vazio e erros em português; recarrega o resumo. Verificação: testes de componente/hook e verificação do README.
- [x] 5.2 Desktop: o mesmo na tela de visão geral/verbas. Verificação: testes Vitest e `lint`/`tsc`.
- [x] 5.3 Android: contrato, gateway e tela/sheet equivalentes. Verificação: testes do módulo compartilhado e build Android.

## 6. Fechamento

- [x] 6.1 Rodar as verificações do README (backend com Kover, web, desktop, MCP, Android) e `graphify update .`. Verificação: todas verdes, sem queda de cobertura abaixo do ADR-0030.

## Workflow follow-up

- Sincronizar specs e arquivar a change depois de implementada e verificada.
