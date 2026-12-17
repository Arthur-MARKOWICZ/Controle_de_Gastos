# Proposal

## Why

Hoje o app só cadastra CDB prefixado (taxa anual fixa). Boa parte dos CDBs
reais rende um percentual do CDI (90%, 100%, 110%...), e o titular não
consegue acompanhá-los: o estimado de um pós-fixado muda a cada decisão do
Copom, então nenhuma taxa fixa o representa. O [ADR-0034](../../../docs/decisions/0034-modulo-de-investimentos.md)
deixou o pós-fixado "para depois"; este é o momento.

Uma checagem da série diária do CDI no BCB (SGS 12, jan/2023 a dez/2026)
mostrou 993 dias úteis e só 20 valores diferentes: o CDI é uma escada que
muda no dia seguinte a cada reunião do Copom. Por isso basta guardar um
período por degrau (cerca de 8 por ano), com a mesma precisão da série
diária.

## What Changes

- O CDB passa a ter um indexador: `PREFIXED` (como hoje) ou `CDI`. No CDI o
  titular informa o percentual do CDI (`cdiPercent`, ex.: "110.00") e não
  informa taxa anual.
- O estimado de um CDB `CDI` é o produto, dia útil a dia útil, de
  `1 + (cdiPercent/100) × CDI do dia`, aplicado ao principal. Segue bruto
  (sem IR/IOF), arredondado só no final com `HALF_EVEN`, sem `double`.
- Nova tabela `cdi_rate_period` (início do período e CDI diário), com seed de
  2023 até hoje na própria migration.
- Novo job diário que consulta a série do CDI no BCB e insere um período novo
  só quando o valor muda. Se o BCB falhar, o último degrau continua valendo.
- Calendário de dias úteis calculado no código (feriados nacionais fixos e
  os derivados da Páscoa), usado só pelo CDB `CDI`.
- API de CDB: `POST` aceita `indexer`/`cdiPercent`; as respostas trazem
  `indexer`, `annualRate` (nulo no CDI) e `cdiPercent` (nulo no prefixado).
  Cliente antigo que não envia `indexer` continua cadastrando prefixado.
- CDB `CDI` com início anterior a 2023-01-01 é rejeitado com 400, porque o
  seed não cobre antes disso.
- O resumo da carteira passa a trazer `indexer` e `cdiPercent` em cada CDB.
- Web e Android: o formulário de cadastro ganha a escolha do indexador e o
  campo "% do CDI"; o item do CDB passa a mostrar "110% do CDI" ou "Prefixado".
- Novo ADR-0039 registra a decisão e emenda o ADR-0034 (alternativas
  "CDB pós-fixado" e "base de 252 dias úteis").
- **Migration**: `cdb_position.annual_rate` deixa de ser `NOT NULL`; os CDBs
  existentes viram `PREFIXED`. Não é breaking para clientes atuais.

## Capabilities

### New Capabilities
- `investments/cdi-rates`: série do CDI por períodos, calendário de dias úteis
  e atualização diária pelo BCB.

### Modified Capabilities
- `investments/cdb-positions`: indexador `CDI`, validação de `cdiPercent` e do
  início, estimado pela série do CDI, campos novos nas respostas.
- `investments/portfolio-summary`: o estimado e o P&L dos CDBs do resumo
  seguem a regra do indexador de cada posição.
- `ui-web/carteira`: cadastro e card de CDB com indexador.
- `ui-mobile/carteira`: cadastro e card de CDB com indexador.

## Impact

- **Backend** (`investments`): `CdbPosition`, `CdbPositionService`,
  `CdbPositionController`, `PortfolioSummaryAssembler`, novos `CdiRatePeriod`,
  calendário, repositório, porta `CdiRateProvider`, adaptador BCB e
  `CdiRateRefresher`; migration V30; exportação do titular
  (`TitularRightsService`) com os campos novos.
- **Clientes**: `web/src/lib/api.ts` e `CarteiraPage`; `InvestmentsContract.kt`,
  `CarteiraScreen.kt` e `AndroidApiGateway.kt`; `mcp/src/generated/api.d.ts`
  regenerado pelo contrato OpenAPI ([ADR-0037](../../../docs/decisions/0037-contrato-openapi-gerado-do-codigo.md)).
- **Documentos**: ADR-0039 (novo), nota de emenda no ADR-0034 e linha nova no
  [inventário de dados](../../../docs/privacy/inventario-de-dados.md) para
  `cdi_rate_period`, além dos campos novos de `cdb_position`.
- **Integração externa nova**: API pública do BCB (SGS), sem credencial.
- **ADRs que restringem**: 0034 (módulo e CDB), 0035 (padrão de job e logs de
  provedor externo), 0006 (dinheiro decimal), 0003 (privacidade nos logs),
  0037 (contrato OpenAPI).

## Fora do escopo

- IR regressivo e IOF; o valor segue bruto e rotulado como estimado.
- Outros indexadores (IPCA+, Selic, LCI/LCA) e fundos.
- CDBs com início anterior a 2023-01-01.
- Editar um CDB já cadastrado (continua só cadastrar e excluir).
- Base de 252 dias úteis para o CDB prefixado; ele segue com 365 dias corridos.
- Cache em memória, filas ou novo módulo: o job reaproveita o `@Scheduled` do
  módulo `investments`.
- MCP e desktop (já fora do dia 1 pelo ADR-0034), exceto a regeneração do tipo
  gerado do contrato.
