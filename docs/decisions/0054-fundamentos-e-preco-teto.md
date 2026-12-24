# ADR-0054: Fundamentos pela bolsai e preço-teto

## Status

Aceito. Emenda o [ADR-0051](0051-cotacao-pela-bolsai.md).

## Data

2026-12-24

## Contexto

A bolsai, já usada para cotação, entrega LPA, VPA, DY e outros fundamentos no plano gratuito
(issue #175). O ADR-0051 deixava os fundamentos fora.

## Decisão

- Porta `FundamentalsProvider`, implementada só pela bolsai: `GET /api/v1/fundamentals/{ticker}`
  para ações e `GET /api/v1/fiis/{ticker}` para FIIs e Fiagros, com a chave só no header.
- A rodada roda depois da de cotações, no mesmo job e trava: tickers com posição sem dado ou com
  mais de 7 dias, os mais antigos primeiro, no máximo 50 por dia. 429, 401 e 403 param a rodada;
  falha mantém o dado anterior; 404, resposta inválida e
  outros 4xx do ticker são lembrados por 7 dias; falha de rede ou 5xx manda o ticker para o fim da
  fila.
- `asset_fundamentals` é dado global, sem `owner_id`, e é apagado quando ninguém tem posição.
- P/L e P/VP usam a cotação do dia. O provento por ação do método Bazin é DY 12m × preço de
  referência do provedor.
- Preço-teto Manual, Bazin ou Graham, com padrão por titular e ajuste por ativo, calculado na leitura.
  Sem texto de recomendação.
- Fundamentos e preço-teto são premium (ADR-0043).

## Pendência: conferência com chave real

Os nomes e as unidades dos campos vêm **apenas da documentação pública** da bolsai; as fixtures de
teste são os exemplos dela. Nenhuma resposta real de `/fundamentals` ou `/fiis` foi conferida, nem a
cobertura de unit, Fiagro, ETF e BDR. Campo ausente ou com outro nome vira null. Antes de confiar nos
números em produção, consultar os dois endpoints com uma chave e ajustar o adaptador se preciso.

## Alternativas consideradas

- Rodada semanal única: estouraria o limite diário.
- Buscar na leitura: a cota passaria a depender de quantas vezes a tela é aberta.

## Consequências e riscos

- Cinco rodadas por semana cobrem até 250 tickers.
- Cotação (até 150) e fundamentos (até 50) usam o limite de 200 requisições por dia inteiro.
- Sem a chave da bolsai não há fundamentos; Bazin e Graham funcionam com valores digitados.
