# Design

## Context

Ver proposal.md. A posição é derivada só de `stock_lot` (`StockPositionAggregator`); o resumo, o snapshot mensal e o apoio ao IR (`InvestmentPositionsQuery`, ADR-0048) leem os lotes. Há uma cotação global por ticker, um snapshot por titular e mês sem data de gravação, e a série do CDI no banco. A bolsai dá 200 requisições por dia e a cotação reserva 150.

## Goals / Non-Goals

**Goals:** um único cálculo de posição líquida para todos os leitores; indicadores calculados na leitura; fundamentos sem estourar a cota.

**Non-Goals:** telas, MCP, módulo novo, cache, eventos societários, backfill de snapshots.

## Decisions

**1. Posição calculada por reprodução.** Uma função de domínio pura recebe compras e vendas em ordem (data; compras antes de vendas) e devolve quantidade, custo e resultado de cada venda. O custo corrente fica em alta precisão e é arredondado na saída. Resumo, listagem, snapshot, IR e validação de excesso usam a mesma função. Alternativa: gravar posição e resultado numa tabela; descartada porque registro retroativo e exclusão exigiriam recalcular e sincronizar.

**2. Tabela `stock_sale`** separada de `stock_lot` (o lote continua sendo compra, e importação, duplicados e classe do ativo não mudam). A classe da venda é a dos lotes do ticker.

**3. Fundamentos gravados em `asset_fundamentals`** (ticker, data de referência, preço de referência, indicadores, `fetched_at`), dado global como `stock_quote`, sem `owner_id`; apagado junto quando o ticker fica sem posição. Não é cache: sobrevive a restart e é a única fonte das leituras, como no ADR-0034. Porta separada `FundamentalsProvider`, implementada só pela bolsai.

**4. A rodada de fundamentos roda depois da de cotações**, no mesmo job e trava. Pega os tickers sem dado ou com mais de 7 dias, os mais antigos primeiro, no máximo 50. Ticker com algum lote FII ou Fiagro usa o endpoint de fundos. 404, resposta inválida e outros 4xx contam como consulta (linha vazia ou só a data) para não repetir antes de 7 dias. Falha de rede ou 5xx grava `attempted_at`, que ordena a fila sem adiar o ticker. Cinco rodadas por semana cobrem 250 tickers. Alternativa: rodada semanal única; descartada porque estouraria o limite diário.

**5. Rendimento calculado na leitura** a partir de `portfolio_snapshot` (soma de ações, FIIs, Fiagros), lotes, vendas e proventos. `complete` do snapshot vale como está, mesmo que a falta seja num título do Tesouro: conservador e sem mudar o esquema. Cada foto grava `recorded_at`; um mês fica sem retorno se alguma compra ou venda com data até o fim dele tem `created_at` posterior à foto do mês, ou, datada até o mês anterior, posterior à foto anterior. Foto antiga sem a hora cai na regra do fim do mês. CDI do período = `CdiRates.growthFactor` com 100%.

**6. Preferências** em `price_ceiling_setting` (por titular: método padrão, yield) e `price_ceiling_asset` (titular + ticker: método e valores digitados). O teto é calculado na leitura; Graham usa `BigDecimal.sqrt`.

**7. Endpoints** sob `/api/v1/investments`: `sales`, `incomes/summary`, `returns`, `indicators`, `price-ceiling/settings` e `price-ceiling/{ticker}`. O teto de cada ativo vem dentro de `indicators`, para o cliente fazer uma chamada. Só `indicators` e `price-ceiling` exigem premium.

**Canais:** só API e OpenAPI. Web, Android, desktop e MCP ficam fora; as mudanças nas respostas existentes são aditivas, exceto a posição líquida, que eles já exibem como vem.

## Campos da bolsai (só documentação; falta conferir com chave real)

Não houve chave disponível (task 1.2 em aberto). Lidos na documentação pública e usados nas fixtures:

- `/fundamentals/{ticker}`: `reference_date` (ISO), `close_price` (BRL), `lpa`, `vpa` (BRL por ação),
  `dividend_yield`, `roe`, `roic`, `gross_margin`, `ebitda_margin`, `net_margin` (percentuais, 12.3 =
  12,3%), `net_debt_ebitda`, `debt_equity`, `ev_ebitda` (múltiplos).
- `/fiis/{ticker}`: `reference_date`, `close_price`, `book_value_per_share` (VPA),
  `dividend_yield_ttm` e `vacancy_pct` (percentuais).

## Risks / Trade-offs

- Excluir um lançamento de um mês já fotografado distorce o Dietz e não é detectável → documentar no contrato e no ADR-0053.
- Importar a carteira deixa os meses anteriores sem rendimento (`RETROACTIVE_ENTRY`) → esperado; melhor que número errado.
- Desdobramento não tratado: quantidade e rendimento ficam errados até o titular corrigir os lançamentos → fora do escopo, registrado no ADR.
- DY do provedor é calculado sobre o preço da data de referência → o provento por ação do Bazin usa esse mesmo preço.
- Nomes e unidades dos campos da bolsai foram lidos só na documentação → a primeira tarefa confirma com chave real; campo ausente vira null.
- Sem a chave da bolsai não há fundamentos → Bazin e Graham funcionam com valores digitados.

## Migration Plan

Uma migração aditiva com quatro tabelas e a coluna `portfolio_snapshot.recorded_at`, na próxima versão livre depois da correção da V49. Rollback: voltar a imagem; as tabelas novas ficam sem uso (vendas registradas deixam de abater a posição até voltar).
