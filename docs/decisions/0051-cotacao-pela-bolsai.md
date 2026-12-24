# ADR-0051: Cotação de fechamento pela bolsai, com a brapi na reserva

## Status

Aceito. Emenda o [ADR-0035](0035-provedor-de-cotacao-de-acoes.md) e o
[ADR-0047](0047-carteira-ampliada.md).

## Data

2026-12-24

## Contexto

O plano gratuito da brapi caiu para 1.000 requisições por mês, o que limita a carteira a 45
tickers (ADR-0047). A bolsai oferece 200 requisições por dia no plano gratuito. Testado em
2026-12-24 com chave gratuita: cotação de ação, unit, FII, ETF e BDR respondem 200; ticker
desconhecido responde 404; histórico e dividendos respondem 403.

## Decisão

- Com `INVESTMENTS_QUOTES_BOLSAI_KEY`, a cotação vem de
  `GET /api/v1/stocks/{ticker}/quote`. A chave vai só no header `X-API-Key`.
- Sem a chave, continua a brapi, como no ADR-0035. A troca é por configuração, sem repetir a
  consulta no outro provedor quando um falha.
- A rodada passa para 06h de terça a sábado (America/Sao_Paulo), porque a bolsai só tem o
  fechamento e o publica perto da meia-noite.
- `quotedAt` é a data do pregão às 18h00, pois a resposta não traz hora.
- O limite padrão de tickers é do provedor: 150 na bolsai, 45 na brapi.

## Alternativas consideradas

- HG Brasil: 30 requisições por dia e chave só na URL.
- Retirar a brapi: a bolsai não tem SLA no plano gratuito e não identifica a empresa nas
  páginas consultadas.

## Consequências e riscos

- O valor das ações atualiza na manhã seguinte, e o snapshot das 19h30 usa o pregão anterior.
  No último dia do mês, o snapshot guarda o fechamento da véspera.
- Os [termos](https://usebolsai.com/termos) permitem exibir os dados aos usuários e proíbem
  redistribuição em massa. A ressalva do ADR-0047 sobre dados da B3 continua.
- Fundamentos da bolsai ficam fora desta decisão; o
  [ADR-0054](0054-fundamentos-e-preco-teto.md) os inclui.
