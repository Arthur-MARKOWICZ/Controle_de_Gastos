# ADR-0053: Venda de ativos, posição líquida e rendimento da carteira

## Status

Aceito. Emenda o [ADR-0034](0034-modulo-de-investimentos.md).

## Data

2026-12-24

## Contexto

A carteira só registrava compras. Sem vendas, a posição, o apoio ao imposto de renda e qualquer
rendimento ficam errados (issue #175).

## Decisão

- Vendas de ações, FIIs e Fiagros ficam em `stock_sale`; `stock_lot` continua sendo só compra.
  A venda não cria lançamento em verba.
- A posição é calculada na leitura, por uma função de domínio que reproduz compras e vendas em
  ordem de data (compras antes das vendas do mesmo dia), com custo médio ponderado e HALF_EVEN só na
  saída. Resumo, listagem, snapshot, apoio ao IR e validação de excesso usam essa função.
- Venda acima da posição na data responde 400; excluir um lote que sustenta uma venda responde 409.
  Excluir uma venda nunca gera excesso.
- Em ticker com venda, os lotes aparecem sem valor atual e P&L, e o ticker fica na classe do primeiro
  lote.
- O rendimento mensal é o Dietz modificado sobre os snapshots de ações, FIIs e Fiagros. Só compras e
  vendas entram no peso do denominador; proventos entram no ganho. Mês sem snapshot, incompleto, com
  base não positiva fica sem retorno. O `complete` do snapshot vale como está.
- `portfolio_snapshot.recorded_at` guarda a hora da foto, atualizada a cada gravação. Fica sem retorno
  o mês em que alguma compra ou venda não aparece numa das fotos: data até o fim do mês e registro
  posterior à foto dele, ou data até o mês anterior e registro posterior à foto anterior. Fotos sem a
  hora usam o fim do mês.

## Alternativas consideradas

- Gravar posição e resultado: registro retroativo e exclusão exigiriam recalcular e sincronizar.
- Venda como lote negativo: mudaria importação, duplicados e a classe do ativo.

## Consequências e riscos

- Excluir um lançamento de um mês já fotografado distorce o rendimento daquele mês e não é detectável.
- Desdobramentos, grupamentos e bonificações não são tratados: quantidade e rendimento ficam errados
  até o titular corrigir os lançamentos.
- Importar a carteira deixa os meses anteriores sem rendimento.
- Não há apuração de imposto sobre as vendas.
- Voltar a imagem faz as vendas deixarem de abater a posição até o retorno.
