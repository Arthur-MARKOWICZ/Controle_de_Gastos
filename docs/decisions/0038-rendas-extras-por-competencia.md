# ADR-0038: Rendas extras por competência

## Status

Aceito

## Data

2026-12-03

## Contexto

O módulo `income` modela só a renda mensal fixa (`MonthlyIncome`, vigente "a
partir de", ADR-0006). 13º, férias, PLR, restituição de IR e freelas ficavam
fora do sistema ou obrigavam a editar a renda do mês, o que a propaga para os
meses seguintes e distorce o histórico (issue #89, NEG-007). Três consumidores
em `ledger` leem só a renda fixa: `LedgerController.summary`,
`LedgerService.historySummary` e `MonthClosingService` (ADR-0036).

A regra `soma-base ≤ renda fixa` (`IncomeChangeConstraint`) e o carry de
`LIMIT`/`FIXED` (ADR-0022) **não mudam**.

## Decisão

1. **Entidade própria `IncomeEntry`** (`income_entry`, `V26`), no módulo
   `income`, separada de `MonthlyIncome`: a renda fixa é 1 por mês e propaga;
   extras são N por mês e não propagam. Sem módulo Modulith novo.
2. **Competência derivada da data.** A coluna `competence` (primeiro dia do mês)
   é gravada na criação a partir de `YearMonth.from(date)`; o fuso
   `America/Sao_Paulo` só define o "mês atual" padrão da listagem.
3. **Remoção lógica** (`deleted_at`), como no ledger (V6): preserva trilha, sem
   job de purga. Índice parcial `(owner_id, competence) WHERE deleted_at IS NULL`.
4. **Leitura entre módulos por `IncomeQuery.extraTotal(ownerId, month)`**
   (`@NamedInterface("query")`). `ledger` não toca o repositório de `income`.
5. **Fórmulas.** `unallocated = max(0, rendaFixa + extras − allocated)`;
   `UNALLOCATED_INCOME = max(0, rendaFixa + extras − somaBases)`;
   `history.income = Σ(rendaFixa + extras)` por mês do intervalo. Mês sem renda
   fixa mas com extras: a renda fixa conta zero e os extras somam.
6. **API** (`/api/v1/income/extra`, `Cache-Control: no-store`, dinheiro como
   string decimal, `application/problem+json`): `POST` cria (201), `GET
   ?month=YYYY-MM` lista com `total`, `DELETE /{id}` remove (204). Valor
   `^\d+(\.\d{1,2})?$` e `> 0`; descrição de 1 a 120 caracteres.
7. **Autorização.** Consultas sempre filtradas por `owner_id` do usuário
   autenticado; id de outro titular, inexistente ou já removido responde 404
   (sem vazar existência). Participantes de verbas compartilhadas não veem
   extras.
8. **Clientes** (web, desktop, Android) registram, listam e removem e recarregam
   o resumo do mês. O MCP só ganha os tipos regenerados do contrato (ADR-0037).

## Alternativas consideradas

| Alternativa | Por que não |
|---|---|
| Editar a renda do mês | Propaga para os meses seguintes e distorce o histórico |
| Estender `MonthlyIncome` com linhas extras | Mistura 1-por-mês com N-por-mês e quebra a semântica "a partir de" |
| Extras elevarem o teto da soma-base | Extra é eventual; liberar base permanente com renda pontual estouraria o plano |
| Exclusão física | Perde trilha; o ledger já usa remoção lógica |

## Consequências

- Inventário de privacidade lista `income_entry` (dado financeiro, exclusão com
  a conta por cascade); nenhum log registra valores.
- Um extra grande infla o não alocado, mas não amplia as bases.
- Sem edição no corte inicial: corrigir exige remover e registrar de novo.
- Rollback: clientes param de chamar; a tabela é inofensiva sem consumidores.

## Quando revisar

- Edição, recorrência ou compartilhamento de rendas extras.
- Teto da soma-base considerar extras.

Relacionados: ADR-0006, ADR-0007, ADR-0022, ADR-0028, ADR-0036, ADR-0037.
