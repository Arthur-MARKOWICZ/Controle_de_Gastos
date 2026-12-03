# Design

## Context

See `proposal.md` — Why. Já existem: `GET /history/summary` (consumi/apliquei,
ADR-0028), saldo mensal sem carry para `LIMIT`/`FIXED` (ADR-0022),
`CONTRIBUTION` só pelo dono, `changeBaseAmount` com `MonthlyAllocationPlan`
(soma-base ≤ renda), e preferências/push (ADR-0033) sem evento de fechamento.
Não há wizard, acknowledgement nem agregação dos três sinais de sobra.

## Goals / Non-Goals

**Goals:**

- Orquestrar no módulo `ledger` uma leitura de fechamento + acknowledgement +
  ações que reutilizam `CONTRIBUTION` e atualização de base.
- Disparar o fluxo só sob demanda na primeira abertura do mês novo (carga
  espalhada; sem cron).
- Manter ADR-0022 intacto: economia em LIMIT é sinal, não saldo transferível.

**Non-Goals:**

- Push mensal, desktop, MCP.
- Módulo Modulith novo.
- Inventar transferência entre verbas ou carry de LIMIT.
- Cache, filas, job no 1º dia útil.

## Decisions

### 1. Capacidade no módulo `ledger` (sem módulo novo)

- **Escolha:** `MonthClosingService` (nome ilustrativo) no `ledger`, com
  controller REST dedicado; Flyway `V25__create_month_closing_ack.sql` (número
  confirma-se na aplicação pelo próximo livre).
- **Por quê:** o fechamento agrega histórico e saldo já calculados no ledger;
  acknowledgement é estado do titular sobre o mês, não notificação.
- **Alternativa rejeitada:** módulo `reporting` — o ritual muta (aporte/plano);
  reporting permanece leitura/export.
- **ADR:** sem módulo novo. Contrato público novo → na aplicação, ADR curto
  (ex. ADR-0036) ou adendo ao ADR-0007 registrando os endpoints de fechamento;
  não altera carry.

### 2. Endpoints

Fuso de negócio: `America/Sao_Paulo`. Mês fechado padrão = mês civil anterior a
`hoje`.

| Método | Caminho | Função |
|--------|---------|--------|
| `GET` | `/api/v1/month-closing?month=YYYY-MM` (month opcional; default = anterior) | Payload de fechamento + `pending` |
| `POST` | `/api/v1/month-closing/{month}/ack` | Só acknowledgement (“manter”) |
| `POST` | `/api/v1/month-closing/{month}/actions` | Ações: lista de aportes e/ou ajustes de base; ack implícito no sucesso |

`Cache-Control: no-store`. Erros em `application/problem+json`. Dinheiro sempre
string decimal com duas casas.

Forma ilustrativa do GET:

```text
{
  month, pending,
  summary: { income, expenses, applied, netBalance },
  signals: [ { kind, envelopeId?, name?, amount } ],
  overruns: [ { envelopeId, name, purpose, amount } ]
}
```

`kind` ∈ `UNALLOCATED_INCOME` | `LIMIT_UNUSED` | `GOAL_UNDERFUNDED`.

### 3. Fórmulas dos sinais (mês fechado M)

- **UNALLOCATED_INCOME:** `max(0, renda_efetiva(M) − Σ provisionFor(verbas próprias ativas, M))`.
  Mesma noção do summary (renda − alocado), sem inventar pool multi-mês na API.
- **LIMIT_UNUSED (por LIMIT própria):** `max(0, capacity(M) − spent(M))` onde
  `capacity = base + CONTRIBUTION do mês` e `spent = EXPENSE do mês` (alinha a
  `monthlyAvailable` / ADR-0022). Não inclui FIXED na economia “positiva” do
  ritual (FIXED é compromisso; sobra tipicamente não é “economia de limite”).
  Se na aplicação FIXED positivo for desejável, fica como extensão — fora do
  corte atual das specs (só LIMIT_UNUSED).
- **GOAL_UNDERFUNDED (por GOAL própria):** `max(0, plannedAmount(M) − contributedInMonth(M))`
  reutilizando a noção de `goalProgressFor` / aporte planejado do mês.
- **Overruns:** LIMIT e FIXED próprias com `availableFor(e, M) < 0`.

Participante/terceiro: sem payload do titular (403 ou pending=false sem
valores — preferir **403** em mutações; GET de quem não é dono de nenhuma verba
própria → pending=false e listas vazias, sem vazar existência de outro
portfólio).

### 4. Persistência do acknowledgement

```sql
CREATE TABLE month_closing_ack (
  owner_id UUID NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
  month    CHAR(7) NOT NULL,  -- YYYY-MM
  seen_at  TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (owner_id, month)
);
```

Sem valores monetários. Entra no inventário de privacidade / exclusão de conta
(cascade pelo `owner_id`).

### 5. Ações

- **Manter:** só `POST .../ack`.
- **Aporte pontual:** `actions` com itens `{ envelopeId, amount }` →
  `LedgerService.register(..., CONTRIBUTION, amount, occurredAt=hoje_SP, description)`
  com descrição estável não sensível (ex. “Fechamento do mês YYYY-MM”). Destino
  MUST ser GOAL / SAVINGS_TARGET / ANNUAL_EXPENSE própria. LIMIT/FIXED → 400.
- **Tornar permanente:** `actions` com `{ envelopeId, newBaseAmount, version }`
  → caminho existente de alteração de base + `ensureFitsIncome`. Optimistic
  locking pela `version` da verba.
- Um `actions` bem-sucedido grava ack do `month` na mesma transação.
- Aporte **não** reduz o número de “não alocado” do summary (plano); o copy da
  UI deixa isso explícito (ver specs de UI).

### 6. Gatilho nos clientes (web + Android)

- Após autenticação, no shell/overview: `GET month-closing` (default mês
  anterior).
- Se `pending=true` → abrir a página de fechamento; senão, seguir.
- Não usar storage local como fonte de verdade do ack (só a API); local MAY
  evitar flicker na mesma sessão.
- Desktop / MCP: não chamam neste change.

### 7. Visual

Layout escolhido: **página única** (web) / lista rolável (Android), seções em
ordem fixa: resumo consumi/apliquei + renda não alocada → sinais e estouros →
decisão da sobra inline (sem passo extra). Padrão “Manter”; primário “Aporte
pontual”; “Tornar permanente” como link secundário, com a soma-base vs. renda
visível ao lado. Contrato da API inalterado.

Tokens existentes: `--accent` (renda não alocada), `--success` (LIMIT_UNUSED),
`--danger` (GOAL_UNDERFUNDED). Rótulos em português além da cor
(`DESIGN.md` / padrões já usados em `data-positive` / `data-negative`).

### 8. Testes

- TDD serviço: sinais (zero, positivo, meta ok), overruns, ack, aporte válido/
  inválido, soma-base, autorização.
- API: contract + OpenAPI.
- UI web + Android: cenários das deltas (marcadores, manter, aporte).

## Risks / Trade-offs

- **[Risk] Usuário interpreta LIMIT_UNUSED como dinheiro guardado** → Mitigação:
  copy + specs proíbem afirmar carry; ação opcional “transformar em aporte”
  deixa claro que é CONTRIBUTION numa meta.
- **[Risk] UNALLOCATED_INCOME não cai após aporte pontual** → Mitigação: copy no
  passo de decisão; CTA secundário “tornar permanente” para quem quer reduzir o
  plano de não alocado.
- **[Risk] Dois dispositivos abrem o ritual ao mesmo tempo** → Mitigação: PK do
  ack é idempotente; segundo ack é no-op; actions com version em bases.
- **[Trade-off] Sem cron** → Quem nunca abre o app no mês novo não vê o ritual
  até abrir — aceito de propósito para carga leve.
- **[Trade-off] FIXED fora de LIMIT_UNUSED** → Evita celebrar “economia” em
  compromisso fixo não pago; overruns de FIXED continuam na seção de estouros.

## Migration Plan

1. Flyway ack + serviço/API + OpenAPI + testes backend.
2. ADR curto do contrato (se aplicável) + inventário de privacidade.
3. Web wizard + gatilho na overview.
4. Android wizard + gatilho pós-auth.
5. Rollback: clientes param de chamar; endpoint pode ficar; tabela ack é
   inofensiva (sem PII financeiro).

## Open Questions

Nenhuma que altere specs ou a abordagem; copy fino dos rótulos na aplicação
segue `DESIGN.md`.
