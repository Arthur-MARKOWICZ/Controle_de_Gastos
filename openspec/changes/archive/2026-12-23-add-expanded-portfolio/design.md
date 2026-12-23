## Context

O módulo `investments` (ADR-0034) tem lotes da B3, CDB (prefixado e CDI), cotação diária pela brapi (ADR-0035), CDI do BCB (ADR-0039) e um resumo calculado na leitura. `PremiumAccess` (ADR-0043) existe e libera todas as contas.

Pesquisa de 2026-12-23: o plano gratuito da brapi anuncia 1.000 requisições por mês e 3 meses de histórico; dividendos de FII exigem plano pago; os termos do site da B3 vedam redistribuição sem consentimento.

## Goals / Non-Goals

**Goals:** os produtos da issue, líquido testável nas bordas, comparação e evolução, em API, web e Android.

**Non-Goals:** ver "Fora de escopo" na proposta.

## Decisions

1. **Tudo no módulo `investments`**, sem módulo, cache ou fila. Depende só de `shared` e `identity`.
2. **LCI/LCA reusam `cdb_position`** com a coluna `product` (`CDB`, `LCI`, `LCA`, padrão `CDB`). O cálculo bruto é o mesmo; tabela e rotas novas seriam cópia. A rota `/api/v1/investments/cdbs` mantém o nome para não quebrar clientes.
3. **Tesouro a preço de mercado.** Um job diário baixa o CSV `precotaxatesourodireto.csv` (cerca de 15 MB, ODbL), lê em fluxo e grava em `treasury_price` só a última linha de cada (tipo, vencimento). A tabela é também o catálogo do cadastro. Valor = quantidade × `PU Venda`. O titular informa o preço unitário pago, então não é preciso histórico de preços.
4. **Poupança** grava a série 195 em tabela própria (mesmo padrão do CDI, janela de 10 anos por consulta) e aceita depósitos desde 2012-05-04.
5. **FII é um `assetType` no lote**, informado pelo titular. O formato do ticker não distingue FII de unit ou ETF.
6. **Imposto em classes puras de domínio** (`IncomeTaxRules`), com as tabelas e datas de corte no código. Ordem: IOF sobre o rendimento, IR sobre o rendimento menos IOF. Cada imposto é arredondado a 2 casas com HALF_EVEN. Dias corridos entre a aplicação e `min(hoje, vencimento)`. Rendimento menor ou igual a zero não paga imposto. É a estimativa de "resgate hoje".
7. **Proventos** em `investment_income`, com o valor bruto informado. O líquido é calculado na leitura. Não geram receita no orçamento (ADR-0034).
8. **Evolução por snapshot.** Um job diário, após a rodada de cotações, faz upsert de `portfolio_snapshot` por (titular, mês); a última gravação do mês vale. Recalcular o passado foi descartado: sem COTAHIST ou plano pago não há preço histórico de ações e FIIs, e um total parcial enganaria.
9. **Comparação sem persistência.** `POST /api/v1/investments/comparisons` projeta CDB, LCI, LCA e poupança com a última taxa conhecida mantida constante. Tesouro a mercado não é projetável e fica fora. A ordem da resposta é a do pedido, sem ranking.
10. **Premium:** sem permissão, os campos líquidos vêm nulos; comparação e evolução respondem 403 `PREMIUM_REQUIRED`.
11. **Orçamento da brapi:** `max-tickers` padrão 45 (22 pregões × 45 = 990).

Canais: API, web e Android. MCP e desktop ficam fora e só recebem tipos regenerados.

## Risks / Trade-offs

- [Cotação de FII pode não vir no plano gratuito; MXRF11 respondeu 401 sem token] → conferir com o token do titular antes de implementar (task 1.1). Se falhar, o FII aparece "Sem cotação" e a decisão volta ao titular.
- [LCI/LCA: a Lei 15.588/2026 (5% de IR em emissões a partir de 2027-01-01) foi lida só em resumo] → conferir o texto no Planalto antes de codar (task 1.2).
- [JCP a 17,5% desde 2026 (LC 224/2025): mesma ressalva] → mesma conferência.
- [Dividendos: a regra de transição da Lei 15.270 e o imposto mínimo anual são ignorados] → rótulo "estimativa".
- [`data de início` é usada como emissão e integralização da LCI/LCA] → texto de ajuda no formulário.
- [Limite de 45 tickers é global] → suficiente para uso pessoal; o log já avisa o excesso.
- [brapi e B3 vedam redistribuição] → antes de abrir o app a terceiros, resolver a licença. Registrar no ADR-0047.
- [CSV do Tesouro muda de formato ou fica fora] → mantém o último preço e mostra a data dele.
- [A change `update-stock-quotes-once-daily-at-close` está implementada e não arquivada] → arquivá-la antes do sync desta.

## Migration Plan

Migrações aditivas (V35+), coluna `product` com padrão `CDB`, lotes existentes como `STOCK`. O FII já cadastrado continua como `STOCK` até ser excluído e recadastrado. Rollback: voltar o código; apagar antes as linhas com `product` diferente de `CDB`.
