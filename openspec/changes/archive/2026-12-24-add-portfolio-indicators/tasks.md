# Tasks

## 1. Pré-requisitos e decisões

- [x] 1.1 Confirmar que a `main` não tem versões Flyway repetidas; verificado quando a aplicação sobe nos testes de integração
- [ ] 1.2 Consultar `/fundamentals` e `/fiis` com uma chave gratuita (ação, unit, FII, Fiagro, ETF, BDR) e salvar as respostas como fixtures de teste, sem a chave; anotar campos e unidades no design
  - Pendente: não há chave da bolsai. Fixtures e campos vêm só da documentação pública (design e ADR-0054); falta conferir com chave real.
- [x] 1.3 Escrever ADR-0053 (vendas, emenda ADR-0034) e ADR-0054 (fundamentos e preço-teto, emenda ADR-0051), com referências nos ADRs emendados

## 2. Vendas e posição líquida

- [x] 2.1 TDD da função de posição (preço médio, parcial, total e recompra, prejuízo, mesma data, excesso, HALF_EVEN); testes de domínio passam
- [x] 2.2 Migração das tabelas novas e endpoints de `sales`, com validação e 404 para terceiro; teste de integração passa
- [x] 2.3 Usar a posição líquida no resumo, na listagem de lotes, no snapshot, em `allocationPct` e nos tickers consultados pela cotação; bloquear exclusão de lote com 409; testes dos cenários passam
- [x] 2.4 Posição líquida e novo aviso no apoio ao IR; testes de `reporting` passam
- [x] 2.5 Exportação e exclusão de `stock_sale` e inventário de dados; teste de direitos do titular passa

## 3. Proventos e rendimento

- [x] 3.1 TDD de totais de 12 meses, yields (custo zero, amortização) e estimativa; expor `incomes/summary` com teste de integração
- [x] 3.2 TDD do Dietz (mês sem snapshot, incompleto, denominador zero, retroativo, venda total) e do encadeamento anual
- [x] 3.3 Expor `returns` com o CDI do período; teste de integração cobre 401 e isolamento entre titulares

## 4. Fundamentos

- [x] 4.1 Porta e adaptador da bolsai para os dois endpoints, com testes sobre as fixtures (404, 429, 401, corpo inválido, campo ausente)
- [x] 4.2 TDD da rodada (7 dias, teto de 50, parada em 429, sem chave, órfãos) e gravação em `asset_fundamentals`
- [x] 4.3 Expor `indicators` com P/L e P/VP do dia; teste cobre LPA negativo, sem cotação, 403 sem premium

## 5. Preço-teto

- [x] 5.1 TDD de Manual, Bazin, Graham (não aplicável, dado ausente, fundo) e margem
- [x] 5.2 Endpoints de preferências e teto dentro de `indicators`; teste cobre ajuste por ativo, 400, 401 e 403
- [x] 5.3 Exportação, exclusão e inventário de dados das preferências e de `asset_fundamentals`; teste passa

## 6. Verificação

- [x] 6.1 `make api-contract-regenerate` e revisar o diff, sem texto de recomendação; `make api-contract-check` passa
- [x] 6.2 `make backend-check` passa, incluindo fronteiras do Modulith e cobertura
