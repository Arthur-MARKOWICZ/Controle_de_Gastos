# Design

## Context

- `CdbPosition` guarda `annual_rate` e calcula o estimado em
  `principal × (1 + taxa)^(dias corridos/365)` com `BigDecimalMath.pow`
  (ADR-0034). `cdb_position.annual_rate` é `NOT NULL`.
- O módulo `investments` já tem um job externo: `StockQuoteRefresher` +
  porta `QuoteProvider` + adaptador `RestClient` (ADR-0035). O padrão de
  falha (parar a rodada, logar só contagens e códigos) é reaproveitado.
- O ADR-0034 rejeitou o pós-fixado no dia 1 e a base de dias úteis. Este
  change os reverte só para o CDI, então precisa de um ADR novo (0039).
- Medição feita na exploração (SGS 12, 2023-01-02 a 2026-12-16): 993 dias
  úteis, 20 valores distintos. O calendário nacional descrito abaixo
  reproduz exatamente esses 993 dias.

## Goals / Non-Goals

**Goals:**
- Estimar CDB `CDI` com a precisão da série diária, guardando só um período
  por mudança de taxa.
- Manter a leitura sem rede: o estimado usa só o PostgreSQL.
- Manter o prefixado intacto (mesma fórmula, mesmos contratos).

**Non-Goals:**
- Projetar CDI futuro: o estimado vai só até hoje.
- Reconciliar com o extrato do banco (IR, IOF, arredondamento por dia
  da B3/CETIP): o valor segue "estimado".
- Corrigir retroativamente períodos já gravados.

## Decisions

### 1. Períodos de taxa constante, não série diária

Tabela `cdi_rate_period(start_date DATE PK, daily_percent NUMERIC(9,6) > 0)`.
Um período vai até o início do próximo. Sem `owner_id`, como `stock_quote`.
Dado do domínio persistido, não cache (ADR-0034 já separou os dois).

Alternativa: uma linha por dia útil (cerca de 250/ano). Mesma precisão, mas
exige backfill e job que insira dias; a escada reduz isso a um insert por
decisão do Copom.

### 2. Seed na migration V30 (2023-01-01 em diante)

A V30 cria a tabela e insere os 20 degraus conhecidos. O primeiro começa em
2023-01-01 (o CDI de 2023-01-02 é "0.050788"; o valor já vinha de agosto/2022).
Início mínimo aceito para CDB CDI = início do primeiro período.

| início | CDI diário (%) | | início | CDI diário (%) |
|---|---|---|---|---|
| 2023-01-01 | 0.050788 | | 2025-01-30 | 0.049037 |
| 2023-08-03 | 0.049037 | | 2025-03-20 | 0.052531 |
| 2023-09-21 | 0.047279 | | 2025-05-08 | 0.054266 |
| 2023-11-03 | 0.045513 | | 2025-06-20 | 0.055131 |
| 2023-12-14 | 0.043739 | | 2026-03-19 | 0.054266 |
| 2024-02-01 | 0.041957 | | 2026-04-30 | 0.053400 |
| 2024-03-21 | 0.040168 | | 2026-06-18 | 0.052531 |
| 2024-05-09 | 0.039270 | | 2026-08-06 | 0.051660 |
| 2024-09-19 | 0.040168 | | 2026-09-17 | 0.050788 |
| 2024-11-07 | 0.041957 | | | |
| 2024-12-12 | 0.045513 | | | |

Antes de escrever a migration, o apply regera essa lista a partir do BCB e
confere com a tabela acima; se o BCB tiver passado por outra mudança entre
hoje e a implantação, ela entra no seed.

### 3. Calendário de dias úteis sem dependência

`BusinessDays` (domínio): seg–sex, menos feriados nacionais fixos (01/01,
21/04, 01/05, 07/09, 12/10, 02/11, 15/11, 25/12; 20/11 só a partir de 2024) e
os móveis derivados da Páscoa (Carnaval = Páscoa−48 e −47, Sexta-feira Santa =
−2, Corpus Christi = +60). Páscoa pelo algoritmo gregoriano anônimo.
Um teste usa a lista real de datas do BCB como fixture e exige igualdade.

Alternativa: biblioteca de feriados. Rejeitada: dependência para ~20 linhas, e
o teste contra a série já protege a regra.

### 4. Cálculo por período, não por dia

Para um CDB `CDI`, para cada período que intersecta `[início, min(hoje,
vencimento))`, conta os dias úteis da interseção `n` e multiplica
`(1 + pct/100 × daily/100)^n`. Potência inteira com `BigDecimal.pow(int)` e
`MathContext.DECIMAL128`; sem `double`, sem `big-math` aqui. Arredonda uma
vez no fim (HALF_EVEN).

O CDI do dia D vale de D até o dia útil seguinte, então o intervalo é
`[início, fim)`: o dia do fim não rende (cenários da spec). Os valores dos
cenários foram calculados fora do código com Decimal de 34 dígitos contra a
série real.

O `estimatedValue` fica no agregado: `CdbPosition.estimatedValue(today,
CdiRates)` recebe a lista de períodos já carregada. Um único carregamento da
tabela por request cobre todas as posições.

### 5. Modelo e migration

- `indexer VARCHAR(8) NOT NULL DEFAULT 'PREFIXED'` com `CHECK` nos dois valores.
- `annual_rate` passa a nullable; `cdi_percent NUMERIC(5,2)` nullable.
- `CHECK` de coerência: PREFIXED exige `annual_rate` e proíbe `cdi_percent`;
  CDI exige `cdi_percent` e proíbe `annual_rate`.
- Linhas existentes ficam PREFIXED pelo default. Rollback seguro enquanto não
  houver CDB CDI; depois dele, voltar exige apagar ou converter essas linhas.

### 6. Contrato da API

- `POST /api/v1/investments/cdbs`: `indexer` opcional (padrão `PREFIXED`);
  `annualRate` só no PREFIXED; `cdiPercent` só no CDI (string, duas casas,
  `0 < x ≤ 300.00`).
- Respostas (listagem, cadastro) e itens de `cdbs` do resumo: `indexer`,
  `annualRate` e `cdiPercent` (o resumo traz só `indexer` e `cdiPercent`).
- `cdiPercent` é percentual (`110.00`), ao contrário de `annualRate`, que é
  decimal (`0.1250`). O nome carrega a unidade e o ADR-0039 registra a
  diferença de propósito: "110.00" é o jeito como o titular fala e lê.
- Entrada inválida e início anterior à série: 400, como os demais erros.
- Mudança aditiva: cliente que não envia `indexer` continua válido.
  Cliente que lê `annualRate` precisa tolerar `null`.

### 7. Atualização pelo BCB

- Porta `CdiRateProvider` no módulo; adaptador `BcbCdiRateProvider` em
  `infrastructure` com `RestClient`, no mesmo estilo do `BrapiQuoteProvider`.
  Endpoint público do SGS 12 (`/dados?formato=json&dataInicial=...`), sem
  credencial. Valor lido como `BigDecimal` do texto; descartar não positivo.
- `CdiRateRefresher`: `@Scheduled` diário às 09:00 em America/Sao_Paulo
  (configurável), `AtomicBoolean` contra rodadas simultâneas, como o
  `StockQuoteRefresher`. Consulta a série desde o início do último período,
  percorre em ordem e, a cada valor diferente do período corrente, insere um
  período com início naquele dia. Inserção idempotente (`ON CONFLICT DO NOTHING`
  pela PK).
- Falha de qualquer tipo: encerra a rodada sem escrever; logs só com
  contagens e códigos.
- Por que 09:00: o BCB publica o CDI de D depois do fechamento de D; às 09:00
  de D+1 o dia anterior já saiu. Se atrasar, a próxima rodada alcança, e o
  recálculo desde o início do último período evita lacuna.

### 8. ADR e inventário

- ADR-0039 "CDB pós-fixado (% do CDI) e série do CDI" com status Aceito,
  alternativas (série diária, CDI único, taxa equivalente digitada, manutenção
  manual) e a nota de que ele altera dois itens rejeitados do ADR-0034.
- ADR-0034 recebe uma nota de emenda apontando para o 0039.
- Inventário de dados: campos novos de `cdb_position` e linha de
  `cdi_rate_period` (dado compartilhado, sem titular, fora da exportação,
  retenção indefinida).

### 9. Canais

- **API**: dona das regras.
- **Web e Android**: indexador no formulário (padrão prefixado), campo "% do
  CDI" (entrada "110" → `"110.00"`), rótulo no item.
- **MCP**: só o tipo gerado (`api.d.ts`) é regenerado; sem ferramenta nova.
- **Desktop**: fora (ADR-0034).

## Risks / Trade-offs

- [Calendário diverge do real num dia] → erro de cerca de 0,05% do saldo
  naquele dia; coberto por teste contra a série real e rótulo "estimado".
- [Job para de rodar e o CDI muda] → o estimado usa o último degrau até a
  próxima rodada bem-sucedida; a correção é automática, pois o início do
  período vem do dia real da mudança.
- [Dia isolado da série fora do degrau] → não ocorreu em 993 dias; se
  ocorrer, o job o trata como mudança de valor e abriria dois períodos (um
  de um dia). Aceito e visível nos logs por contagem.
- [BCB muda o endpoint ou o formato] → a rodada falha sem escrever e o
  estimado segue o último degrau; trocar de provedor é um adaptador novo
  atrás da porta.
- [Cliente web/Android antigo recebe `annualRate` nulo] → atualizar os tipos
  nos dois clientes no mesmo change; contrato aditivo para o resto.
- [CDB antes de 2023] → recusado com 400 em vez de estimar errado.

## Migration Plan

1. Deploy da V30 (tabela, seed, colunas e checks). CDBs existentes viram
   PREFIXED sem mudança de comportamento.
2. Deploy do backend com indexador e job.
3. Deploy web e Android. Backend antigo com cliente novo falharia no `POST`
   CDI (400 por campo desconhecido); por isso o backend vai primeiro.
4. Rollback: reverter o app; a V30 fica (colunas aditivas), exceto se já
   houver CDB CDI, caso em que as linhas são removidas antes de reverter
   `annual_rate NOT NULL`.
