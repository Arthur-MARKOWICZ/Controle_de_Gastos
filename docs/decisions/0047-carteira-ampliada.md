# ADR-0047: Carteira ampliada: produtos, líquido, comparação e evolução

## Status

Aceito. Emenda o [ADR-0034](0034-modulo-de-investimentos.md),
o [ADR-0035](0035-provedor-de-cotacao-de-acoes.md) e
o [ADR-0039](0039-cdb-pos-fixado-cdi-e-serie-do-cdi.md).

## Data

2026-12-23

## Contexto

A carteira só conhecia CDB e ações, em valores brutos. A issue #147 pede Tesouro, LCI,
LCA, poupança, FII, proventos, rendimento líquido, comparação e evolução.

## Decisão

- **Tudo no módulo `investments`**, sem módulo, cache, fila ou dependência nova.
- **LCI/LCA** são o cadastro de CDB com `product`; a rota continua `/api/v1/investments/cdbs`
  (amplia o ADR-0039). FII é `assetType` do lote.
- **Imposto e IOF** ficam em `IncomeTaxRules`, com tabelas e datas de corte no código; é a
  estimativa de "resgate hoje", com HALF_EVEN por imposto (revoga o "sem IR/IOF" do ADR-0034).
- **Fontes novas:** CSV `precotaxatesourodireto.csv` do Tesouro Transparente (ODbL), do qual
  se guarda só o último preço de cada título, e a série 195 do BCB (janelas de 10 anos).
- **Proventos** são lançados à mão e não geram receita no orçamento.
- **Evolução** vem de um snapshot diário (upsert por titular e mês). O passado anterior à
  implantação não é estimado (revoga o "sem histórico" do ADR-0034).
- **Premium** (ADR-0043): sem acesso, os campos líquidos vêm nulos; comparação e evolução
  respondem 403 `PREMIUM_REQUIRED`. Cadastrar continua livre.
- **Orçamento da brapi** (emenda o ADR-0035): `max-tickers` padrão 45 (22 pregões × 45 = 990).

## Alternativas consideradas

- Tabela e rotas próprias para LCI/LCA: cópia do CDB.
- Recalcular a evolução do passado: exigiria COTAHIST ou plano pago; total parcial enganaria.
- Ranking ou destaque na comparação: recomendação de investimento (CVM).

## Consequências e riscos

- Os textos legais (Lei 15.588/2026 arts. 36, 38 e 40; LC 224/2025 arts. 8º e 14; Lei
  15.270/2025 art. 6º-A; anexo do Decreto 6.306; Lei 11.033 art. 1º) foram conferidos no
  texto oficial do Planalto em 2026-12-23, sem divergência.
- A regra de transição dos dividendos e o imposto mínimo anual são ignorados.
- A cotação de FII no plano gratuito da brapi não foi conferida (sem token); se falhar, o
  FII aparece "Sem cotação".
- **Licença de dados:** brapi e B3 vedam redistribuição sem consentimento. Antes de abrir o
  app a terceiros, resolver a licença. O CSV do Tesouro é ODbL (atribuição).
