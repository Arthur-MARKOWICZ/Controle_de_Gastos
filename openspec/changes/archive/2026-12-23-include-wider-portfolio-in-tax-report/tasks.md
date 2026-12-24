# Tasks

## 1. Backend

- [x] 1.1 Testes em `TaxSupportApiIntegrationTest` para FII, LCI/LCA, Tesouro, poupança, proventos, terceiro e o novo aviso; verificar que falham
- [x] 1.2 Ampliar `InvestmentPositionsQuery` (e a data de corte de LCI/LCA em `IncomeTaxRules`); verificar com `ModularityTest`
- [x] 1.3 Novas seções e aviso em `PremiumReportService`; verificar que os testes de `reporting` passam

## 2. Web e Android

- [x] 2.1 Atualizar o aviso em `ReportsPage.tsx` e seu teste; verificar com vitest
- [x] 2.2 Atualizar o aviso em `ReportsScreen.kt` e `ReportsScreenUiTest.kt`; verificar com `make mobile-check`

## 3. Integração

- [x] 3.1 Rodar `./gradlew check`, web `tsc`/testes/build e `openspec validate --specs`; abrir um PDF e um XLSX com dados de cada seção
