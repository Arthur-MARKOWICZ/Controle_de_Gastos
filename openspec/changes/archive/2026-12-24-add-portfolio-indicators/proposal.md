# Proposal

## Why

A Carteira mostra custo, valor atual e proventos totais, mas não responde quanto rendeu, quanto de proventos cada ativo pagou nem como o ativo se compara a um preço-teto (issue #175). Sem registrar vendas, o rendimento fica errado. A bolsai, já usada para cotação (ADR-0051), entrega LPA, VPA, DY e outros fundamentos no plano gratuito, o que o texto da issue ainda não previa.

## What Changes

- Registro de vendas de ações, FIIs e Fiagros, com preço médio e resultado realizado; a posição passa a ser compras menos vendas, inclusive no apoio ao imposto de renda.
- Proventos por ativo e por mês nos últimos 12 meses, yield sobre custo e sobre valor atual e estimativa dos próximos 12 meses.
- Rendimento mensal e do ano (Dietz modificado) de ações, FIIs e Fiagros, comparado com o CDI.
- Participação de cada ativo na carteira.
- Fundamentos por ativo (premium), com uma requisição por ticker por semana (`/fundamentals` ou `/fiis`); P/L e P/VP calculados com a cotação do dia.
- Preço-teto Manual, Bazin e Graham (premium), com padrão por titular e ajuste por ativo.

Premium (ADR-0043): só fundamentos e preço-teto. Vendas, proventos, rendimento, CDI e participação são gratuitos.

### Fora do escopo

- Telas web, Android e desktop e ferramentas MCP (issue própria).
- `/stats` da bolsai (52 semanas, volatilidade, beta) e o que é do plano pago (dividendos, histórico, eventos societários).
- Desdobramentos, grupamentos e bonificações.
- Resgates de CDB, Tesouro e poupança; por isso a renda fixa fica fora do rendimento.
- Apuração de imposto sobre vendas.
- Importar vendas por planilha.
- Linguagem de recomendação de compra ou venda.

## Capabilities

### New Capabilities

- `investments/stock-sales`: vendas, preço médio, resultado realizado e posição líquida.
- `investments/portfolio-returns`: rendimento Dietz modificado e comparação com o CDI.
- `investments/asset-fundamentals`: fundamentos vindos da bolsai e múltiplos do dia.
- `investments/price-ceiling`: preço-teto, preferências e margem até a cotação.

### Modified Capabilities

- `investments/investment-income`: agregados de 12 meses, yields e estimativa.
- `investments/stock-lots`: excluir um lote não pode deixar venda sem compra.
- `investments/portfolio-summary`: posição líquida de vendas e participação por ativo.
- `investments/stock-quotes`: ticker totalmente vendido não consome cota.
- `reporting/tax-support`: posições líquidas de vendas e novo texto do aviso.

## Impact

- Backend, módulo `investments` (sem módulo novo), `privacy` (exportação e exclusão) e `reporting`.
- Migração Flyway nova, endpoints novos em `/api/v1/investments` e `docs/api/openapi.yaml`.
- Inventário de dados.
- ADRs: novo ADR-0053 (vendas, emenda o ADR-0034) e ADR-0054 (fundamentos e preço-teto, emenda o ADR-0051); respeitam ADR-0043, ADR-0047 e ADR-0048.
- Cota da bolsai: até 50 das 200 requisições diárias passam a ser usadas pelos fundamentos. Sem cache, fila ou serviço novo.
- Pré-requisito: a `main` tem duas migrações `V49__`; isso precisa ser corrigido antes.
