# Design

## Context

- `MonthlyIncome` (`monthly_income`, PK owner + `YearMonth`) é lida por `IncomeQuery.findEffective` com semântica "a partir de" (`findEffectiveAtOrBefore`). Três consumidores em `ledger` leem só essa renda: `LedgerController.summary` (`unallocated`), `LedgerService.historySummary` (`incomeForIntersectingMonths`) e `MonthClosingService` (`UNALLOCATED_INCOME`).
- `IncomeChangeConstraint` (implementado em `envelopes`) impede renda fixa menor que a soma-base. Essa regra não muda.
- Remoção lógica já existe no ledger (`deleted_at`, V6). Próxima migração livre: V26. Próximo ADR: 0038.
- Fuso de negócio: `IncomeService.BUSINESS_ZONE` (America/Sao_Paulo).

## Goals / Non-Goals

**Goals:**
- Registrar, listar e remover rendas avulsas por competência, somadas ao não alocado, ao histórico e ao fechamento.
- Manter renda fixa, soma-base e carry de `LIMIT`/`FIXED` exatamente como estão.

**Non-Goals:**
- Edição, recorrência, compartilhamento, tools novas do MCP, cache, módulo novo.

## Decisions

1. **Entidade e tabela novas dentro do módulo `income`.** `income_entry(id uuid PK, owner_id FK user_account ON DELETE CASCADE, competence char(7), amount numeric(19,2) CHECK > 0, description varchar(120), received_on date, created_at, deleted_at)`, índice parcial `(owner_id, competence) WHERE deleted_at IS NULL`.
   *Alternativa rejeitada:* estender `MonthlyIncome`. Ela é 1 por mês e propaga; extras são N por mês e não propagam.
2. **Competência derivada da data**, gravada na coluna `competence` na criação (`YearMonth.from(date)`; a data já é `LocalDate`, então o fuso só importa para o "mês atual" padrão). Sem campo separado para o usuário errar.
3. **Remoção lógica** (`deleted_at`), igual ao ledger: preserva trilha, sem job de purga.
4. **Leitura entre módulos por `IncomeQuery`** (`@NamedInterface("query")`), com `extraTotal(ownerId, month)` e, para o histórico, `extraTotal` por mês do intervalo (mesmo laço de `incomeForIntersectingMonths`). `ledger` não toca o repositório de `income`. Sem dependência inversa.
5. **Fórmulas.** `unallocated = max(0, rendaFixa + extras − allocated)`; `UNALLOCATED_INCOME = max(0, rendaFixa + extras − somaBases)`; `history.income = Σ(rendaFixa + extras)`. Mês sem renda fixa configurada mas com extras: a renda fixa conta zero e os extras somam (hoje `summary` zera o não alocado sem renda; passa a usar os extras).
6. **API** (`/api/v1/income/extra`, `no-store`, string decimal, `problem+json`): `POST` cria, `GET ?month=YYYY-MM` lista com `total`, `DELETE /{id}` remove. Validação de valor como em `IncomeController.moneyFrom` (`^\d+(\.\d{1,2})?$`, > 0). Contrato em `docs/api/openapi.yaml`; clientes e tipos do MCP regeneram do contrato.
7. **Autorização:** consultas sempre filtradas por `owner_id` do usuário autenticado; id de outro dono responde 404 (sem vazar existência).
8. **Clientes:** web, desktop e Android reaproveitam o resumo do mês já carregado; após criar/remover, recarregam o resumo. MCP: só tipos regenerados.

## Risks / Trade-offs

- **Não alocado pode inflar com um extra grande** e o usuário achar que pode ampliar bases: mitigado porque soma-base continua limitada pela renda fixa (cenário em spec).
- **Mês sem renda fixa** passa a mostrar não alocado = extras (mudança sutil do `summary`); coberto por teste.
- **Dado financeiro novo:** entra no inventário de privacidade, sem log de valores.
- **Sem edição:** corrigir exige remover e registrar de novo; aceitável no corte inicial.
