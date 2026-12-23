# Design

## Context

Verbas pertencem a um proprietário; o teto de renda é calculado em `envelopes`
(`MonthlyCommittedAllocation`, `EnvelopeIncomeConstraint`). Projeção e fechamento
(`ledger`) somam as verbas do titular. Alertas passam por eventos para `notifications`
(ADR-0033, 0043), e `PremiumAccess` é o ponto único premium.

## Goals / Non-Goals

**Goals:** separar PF/PJ com a menor mudança nas telas atuais; regras legais em um só
lugar, com fonte e data.
**Non-Goals:** ver "Fora do escopo" em proposal.md.

## Decisions

1. **Módulo novo `business`** (perfil, receitas, limite, DAS), registrado no ADR-0049.
   `envelopes` e `ledger` dependem dele; ele não depende deles. A checagem de troca para
   `COMBINED` usa uma porta em `business` implementada por `envelopes`, como
   `IncomeChangeConstraint` faz com `income`. Alternativa rejeitada: colocar em
   `income`, que misturaria renda pessoal e faturamento.
2. **Contexto é uma coluna da verba** (`context`, padrão `PERSONAL`); lançamentos não
   mudam. Alternativas rejeitadas: contexto por lançamento (mais telas) e alternador
   global de dois mundos (toca quase todo endpoint).
3. **Modo separado/junto é do perfil**, vale para a conta e segue o proprietário da
   verba. Filtra-se em um ponto ("verbas que contam no orçamento pessoal") usado pelo
   teto, resumo, projeção e fechamento. O resumo continua listando todas as verbas, com
   `context`; só os totais mudam. Toda leitura de verba traz `countsInPersonalBudget`,
   calculado pelo modo do dono: participantes não conhecem o perfil dele, então os clientes
   usam o campo nos totais que somam. O dono troca o contexto de verba existente pelo menu do
   card (web) e pela edição (Android).
4. **Limites em uma tabela no código** (`MeiLimits`), com vigência, anual, mensal, lei e
   data de conferência, devolvidos pela API. Uma mudança de lei é uma nova linha e um
   deploy. Alternativa rejeitada: tabela no banco ou configuração, sem uso sem tela de
   administração. Fontes: LC 123/2006 art. 18-A (redação da LC 155/2016) até 2026;
   LC 238/2026 para 2027 e 2028+, conferida em 2026-12-23.
5. **Receita própria** (`business_revenue`), com remoção lógica como `income_entry`.
6. **Alertas por evento** sem valores (`MeiLimitReached`, `DasDue`), com índice único
   por dono, ano e faixa e por dono e competência: colunas `due_date` (1º de janeiro do ano,
   ou o vencimento do DAS) e `threshold` (80 ou 100, nova). Esses alertas não têm verba, então
   `in_app_alert.envelope_id` e `envelope_name` passam a aceitar nulo (também nos DTOs da API,
   web e Android; um `CHECK` mantém a obrigatoriedade para os demais tipos). O limite é avaliado ao registrar
   receita; comparação `faturamento × 100 ≥ limite × 80`, sem arredondar. O DAS usa job
   diário às 09:00 de America/Sao_Paulo e no arranque, como `BillDueNotifier`.
7. **Contrato:** `GET/PUT/DELETE /api/v1/business/profile`,
   `GET/POST /api/v1/business/revenues`, `DELETE .../revenues/{id}`,
   `GET /api/v1/business/revenues/summary?year=`, `GET /api/v1/business/das`,
   `PUT/DELETE /api/v1/business/das/{AAAA-MM}`; `context` opcional em verbas;
   `meiLimit` e `dasDue` opcionais nas preferências. Dinheiro como `{amount, currency}`.
8. **Canais:** API, web e Android. Desktop e MCP ficam sem telas e ferramentas.

## Risks / Trade-offs

- Cliente antigo (desktop, APK) que some verbas localmente mostra total com PJ → conferir
  na implementação e usar os totais da API.
- Aviso novo aparece sem texto em APK antigo → opt-in, como no ADR-0043.
- Lei muda de novo (há projeto para outros valores) → fonte e data na tela; atualizar `MeiLimits`.
- Dia 20 sem expediente adia o vencimento → o texto diz isso; o lembrete usa o dia 20.
- No modo `COMBINED`, o faturamento não vira renda → a tela explica que o pró-labore
  deve ser registrado como renda.
- Verba compartilhada do negócio expõe `context` aos participantes → não é dado sensível além da verba.

## Migration Plan

Migração V48: tabelas `business_profile`, `business_revenue`, `das_payment`; colunas
`in_app_alert.threshold` e `envelope.context` com padrão `PERSONAL`; preferências e tipos de alerta novos.
Aditiva. Rollback: apagar alertas dos tipos novos antes de voltar o código.
