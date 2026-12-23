## 1. Conferências e decisão

- [ ] 1.1 Conferir com o token do titular que a brapi gratuita cota um FII (ex.: MXRF11); se não, parar e perguntar
      pendente: conferir em produção (sem token nesta máquina; o titular decidiu seguir). Se a brapi não cotar FII, ele aparece "Sem cotação".
- [x] 1.2 Conferir no Planalto a Lei 15.588/2026 (LCI/LCA), a LC 224/2025 (JCP), a Lei 15.270/2025 (dividendos) e o decreto do IOF; corrigir specs se divergirem
- [x] 1.3 Escrever o ADR-0044 (emendas aos ADRs 0034, 0035 e 0039, fontes, licença de dados) e marcar as emendas nos três

## 2. Imposto (domínio, TDD)

- [x] 2.1 IR regressivo e IOF com testes de borda (180/181, 360/361, 720/721, dias 1, 29, 30, rendimento negativo)
- [x] 2.2 LCI/LCA por data de emissão
- [x] 2.3 Proventos: JCP por data, limite de dividendos por empresa e mês, isentos

## 3. Produtos no backend (TDD)

- [x] 3.1 `product` em `cdb_position` (migração, API, exportação)
- [x] 3.2 `assetType` no lote e `max-tickers` padrão 45
- [x] 3.3 Poupança: série 195, job, cálculo por aniversário, API
- [x] 3.4 Tesouro: importação do CSV em fluxo, catálogo, posições, API
- [x] 3.5 Proventos: tabela e API
- [x] 3.6 Autorização, exportação, exclusão de conta e inventário de dados para as tabelas novas

## 4. Resumo, comparação e evolução (TDD)

- [x] 4.1 Resumo com os produtos novos, líquido e `PremiumAccess`
- [x] 4.2 Comparação
- [x] 4.3 Snapshot mensal (job) e leitura da evolução
- [x] 4.4 Regenerar OpenAPI e clientes; fronteiras do Spring Modulith passando

## 5. Web

- [x] 5.1 Cadastro e listagem de Tesouro, LCI/LCA, poupança, FII e proventos, com testes
- [x] 5.2 Líquido, comparação e evolução, com testes
- [x] 5.3 Verificar no navegador em tela estreita e larga, claro e escuro
      Em 375 px a casca do app (AppShell) já estoura para 553 px também em /configuracoes: anterior a esta change.

## 6. Android

- [x] 6.1 Contrato e gateway, com testes
- [x] 6.2 Telas de cadastro e listagem, com testes de UI
- [x] 6.3 Líquido, comparação e evolução, com testes de UI

## 7. Fechamento

- [x] 7.1 Rodar as verificações do README e `graphify update .`
      `graphify update .` não se aplica: a worktree não tem graphify-out/
