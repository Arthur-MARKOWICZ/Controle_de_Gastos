# Design

## Context

`ledger_entry.envelope_id` é `NOT NULL` e dono, autoria, visibilidade, saldo e alertas derivam da verba (`LedgerService.register` começa em `envelopes.getVisible`). Ver proposal.md - Why. A change #88 (fechamento do mês) ainda não está em `main`.

## Goals / Non-Goals

**Goals:**
- Lançar gasto sem escolher verba sem tocar no modelo de lançamento nem nos agregados.
- Criação idempotente e segura sob concorrência.

**Non-Goals:**
- Atalho em web/desktop, MCP, fila de pendentes, recorrentes sem verba.

## Decisions

1. **Verba de sistema, não `envelope_id` nulo.** Mantém `NOT NULL`, FKs, permissões e consultas. Alternativa descartada: nulo, que obrigaria tratar órfão em histórico, pesquisa, relatórios, alertas e fechamento.
2. **Coluna `system_kind VARCHAR(20) NULL` em `envelope`** (valor `UNCATEGORIZED`) com índice único parcial `(owner_id, system_kind) WHERE system_kind IS NOT NULL` (migração V28). Alternativa: casar pelo nome "Sem categoria", frágil porque a pessoa pode criar verba com esse nome.
3. **Endpoint `PUT /api/v1/envelopes/uncategorized`** devolve o `EnvelopeResponse` existente (200). `EnvelopeService.getOrCreateUncategorized()` busca por `(owner, system_kind)`; se não existir, cria e, em `DataIntegrityViolationException`, relê. Alternativa: endpoint de gasto sem `envelopeId`, que muda o contrato de lançamento e o OpenAPI sem ganho.
4. **Imutabilidade no domínio:** `Envelope.isSystem()`; `rename`, `changeFinancialConfiguration`, `archive` e adicionar participante lançam exceção de regra (mapeada para 409/422 no handler existente). Corpo da recusa em pt-BR, sem dados pessoais.
5. **Sem alertas:** `LedgerAlertListener`/`AlertService` ignoram verba `isSystem()`. Verificar na implementação se o evento `ExpenseRecorded` já carrega o dado necessário; se não, consultar a verba.
6. **Android:** a folha insere "Sem categoria" como opção fixa; ao confirmar, chama o `PUT` e então o POST de entry. Cliente regenerado a partir do OpenAPI (spec `quality/api-contract`).
7. **Reclassificar:** reutiliza a edição de lançamento que move entre verbas; apenas cobrir com teste que a origem pode ser a verba de sistema.

## Risks / Trade-offs

- [Saldo sempre negativo na verba (base 0)] → Visão geral e Verbas já mostram negativo; no Android rotular como "gastos sem categoria" e não destacar como estouro. Ajuste visual fica na tarefa do Android.
- [Fechamento do mês pode tratar o negativo como estouro] → revisar quando #88 entrar em `main`; registrado como fora de escopo.
- [Verba aparece em web/desktop como verba comum, sem proteção visual] → a API recusa edição/arquivamento; mensagem de erro basta nesta entrega.
- [Corrida na criação] → índice único + releitura.

## Migration Plan

V25 adiciona coluna nula e índice; sem backfill. Rollback: remover índice e coluna (verbas já criadas viram comuns, o que é inofensivo).
