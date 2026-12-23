# ADR-0039: CDB pós-fixado (% do CDI) e série do CDI

## Status

Aceito

## Data

2026-12-17

> **Emenda (2026-12-23):** pelo [ADR-0044](0044-carteira-ampliada.md), o cadastro de CDB passa a cobrir LCI e LCA.

## Contexto

O [ADR-0034](0034-modulo-de-investimentos.md) limitou o CDB ao prefixado e
rejeitou, para o dia 1, o pós-fixado (exigiria a série do CDI) e a base de dias
úteis (exigiria calendário de feriados). Boa parte dos CDBs reais rende um
percentual do CDI, e nenhuma taxa fixa representa esse CDB, porque o CDI muda a
cada decisão do Copom.

A série diária do CDI no BCB (SGS 12), de 2023-01-02 a 2026-12-16, tem 993 dias
úteis e só 20 valores distintos: é uma escada. Restrições que valem aqui:
dinheiro em `BigDecimal` ([ADR-0006](0006-valores-monetarios-decimais-e-renda-mensal.md)),
proibição de cache sem ADR, padrão de job e de logs de provedor externo
([ADR-0035](0035-provedor-de-cotacao-de-acoes.md)), privacidade nos logs
([ADR-0003](0003-privacidade-desde-a-concepcao.md)) e contrato gerado do código
([ADR-0037](0037-contrato-openapi-gerado-do-codigo.md)).

## Decisão

1. **Indexador no CDB.** `cdb_position.indexer` é `PREFIXED` (como hoje, 365
   dias corridos) ou `CDI`. No `CDI` o titular informa `cdiPercent`, sem
   `annualRate`. Posições antigas viram `PREFIXED`.
2. **`cdiPercent` é percentual; `annualRate` é decimal.** `cdiPercent` "110.00"
   significa 110% do CDI (duas casas, `0 < x <= 300.00`); `annualRate` "0.1250"
   significa 12,50% a.a. (quatro casas). A diferença é de propósito: "110%" é
   como o titular fala e lê, e o nome do campo carrega a unidade.
3. **Estimado do CDI:** `principal × Π (1 + cdiPercent/100 × CDI_dia/100)` com um
   fator por dia útil `D`, `início <= D < min(hoje, vencimento)`. Bruto (sem
   IR/IOF), arredondado só no final com `HALF_EVEN`, sem `double`.
4. **Série do CDI em períodos:** tabela `cdi_rate_period(start_date, daily_percent)`,
   um período por degrau (cerca de 8 por ano), sem titular. É dado do domínio
   persistido, não cache. Seed na migration de 2023-01-01 em diante; CDB `CDI`
   com início anterior é rejeitado (400).
5. **Calendário de dias úteis no código** (`BusinessDays`): segunda a sexta,
   menos feriados nacionais fixos, móveis derivados da Páscoa e 20/11 desde
   2024. Um teste exige igualdade com os 993 dias da série publicada.
6. **Atualização diária** (`CdiRateRefresher`, porta `CdiRateProvider`,
   adaptador `RestClient` do SGS 12), 09:00 em America/Sao_Paulo: insere um
   período novo só quando o valor muda, no primeiro dia do valor novo. Se o BCB
   falhar, o último degrau continua valendo. Logs só com contagens e códigos.
7. **Privacidade:** `cdi_rate_period` é dado de referência comum, fora da
   exportação e da exclusão de conta. Os campos novos de `cdb_position` seguem
   o regime da tabela.

## Alternativas consideradas

| Alternativa | Por que não |
|---|---|
| Série diária (uma linha por dia útil) | Mesma precisão, mas exige backfill e job que insira dias; a escada reduz a um insert por decisão do Copom |
| CDI único digitado pelo titular | Errado assim que o Copom decide; empurra a manutenção para o titular |
| Taxa anual equivalente digitada | Não acompanha mudanças do CDI e esconde o contrato real do CDB |
| Manutenção manual da tabela do CDI | Depende de deploy a cada reunião do Copom |
| Biblioteca de feriados | Dependência para cerca de 20 linhas; o teste contra a série real já protege a regra |
| Consultar o BCB a cada leitura | A leitura passaria a depender de rede (mesma razão do ADR-0034 para cotações) |

## Consequências

- **Emenda ao ADR-0034:** as alternativas "CDB pós-fixado" e "base de 252 dias
  úteis" deixam de valer só para o CDI. O prefixado segue com 365 dias
  corridos.
- Nova integração externa: API pública do BCB (SGS), sem credencial. Antes de
  produção, conferir os termos de uso, como o ADR-0035 exige para a brapi.
- O [inventário de dados](../privacy/inventario-de-dados.md) ganha os campos
  novos de `cdb_position` e a linha de `cdi_rate_period`.
- Cliente que lê `annualRate` precisa tolerar `null`; o contrato é aditivo.
- Fora do escopo: IR/IOF, outros indexadores, CDB anterior a 2023, edição de
  CDB e projeção de CDI futuro.
