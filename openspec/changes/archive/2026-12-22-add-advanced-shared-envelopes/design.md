# Design

## Context

- `envelope_participant` (módulo `envelopes`) guarda só `envelope_id`, `user_id`, `added_at`, `added_by`. O proprietário convida, remove e abastece; o participante lê a verba e registra `EXPENSE` (ADR-0026).
- `ledger_entry` já distingue `owner_id` (dono da verba) de `author_id` (quem registrou), o que permite calcular quanto cada pessoa pagou.
- A renda é `monthly_income` por titular e mês; hoje só o titular a lê (inventário de dados). Ver proposal.md para motivação.

## Goals / Non-Goals

**Goals:**
- Todas as regras no backend (API é a fonte), clientes só apresentam.
- Nenhum participante lê dado que não foi autorizado; renda de terceiros só com consentimento.
- Cálculos determinísticos em `BigDecimal` com duas casas e soma exata.

**Non-Goals:**
- Cobrança, gating por plano, pagamento real, MCP, desktop, aporte de participante.

## Decisions

1. **Onde mora a regra:** novos serviços no módulo `sharing`; `envelopes` ganha só as colunas e o acesso à persistência; `sharing` lê renda via interface pública de `income` (sem acessar repositório). Sem módulo novo.
2. **Modelo de dados (V32):**
   - `envelope`: `split_mode` (`EQUAL` padrão) e `approval_threshold` (nulo = sem aprovação).
   - `envelope_participant`: `profile` (`MEMBER` padrão), `approval_limit`, `monthly_allowance`, `income_use_consent_at`, `income_display_consent_at` (nulos = sem consentimento).
   - `pending_expense`: id, envelope_id, requester_id, amount, description, occurred_at, status (`PENDING|APPROVED|REJECTED`), decided_by, decided_at, ledger_entry_id, created_at.
   - `settlement_payment`: id, envelope_id, payer_id, receiver_id, amount, registered_at (só o credor registra).
3. **Divisão por renda:** meta = `baseAmount` da verba. Percentual `p = meta / Σ renda` dos `MEMBER` (incluindo o dono) no mês; parte de cada um = `p × renda`, arredondada a duas casas com o resto de centavos no maior contribuinte, de modo que a soma seja exatamente a meta. Se algum `MEMBER` não consentiu o uso da renda, ou não tem renda no mês, a resposta é `409` com a lista de quem falta (sem valores de renda).
4. **O que a divisão expõe:** percentual e parte de cada um. A renda em si só aparece para outro participante se o dono dela deu o consentimento de exibição. Com dois participantes, parte e percentual permitem inferir a razão entre rendas; isso é aceito e comunicado no texto do consentimento de uso.
5. **Acerto de contas:** período `[from, to]`. `pago_i` = soma de `EXPENSE` ativos autorados por `i` na verba; `total` = soma de todos; parte justa = `total × peso_i` (`EQUAL`: 1/n; `INCOME_PROPORTIONAL`: renda_i/Σ renda dos `MEMBER`); saldo = pago − parte justa. Só `MEMBER` participa; gastos de `DEPENDENT` saem da verba (mesada) e não entram. Transferências: algoritmo guloso que pareia maior devedor com maior credor (no máximo n−1 transferências). `settlement_payment` entra como crédito do pagador e débito do recebedor.
6. **Aprovação:** na criação de `EXPENSE` por participante, se `valor > limite efetivo` (limite do participante, senão o da verba) ou `gasto do mês sem aprovação + valor > mesada`, grava `pending_expense` e responde `202` sem tocar o ledger. Aprovar cria o lançamento via `LedgerService` com `author_id` do solicitante e `occurred_at` original; rejeitar só muda o status. Só o proprietário decide. Gastos do proprietário nunca ficam pendentes. Saldo e alertas só consideram o ledger.
7. **Visibilidade por perfil:** consultas de ledger, saldo e divisão de verba compartilhada passam por um filtro único no serviço: `DEPENDENT` vê só os próprios lançamentos e pendências; `MEMBER` vê tudo da verba, exceto renda de terceiros sem consentimento.
8. **Eventos:** `pending_expense` criado, aprovado e rejeitado publicam eventos consumidos por `notifications/event-alerts` (sem valor nem descrição em logs).
9. **Clientes:** web e Android seguem os endpoints; gerar contratos pelo OpenAPI (ADR-0037).

Alternativas descartadas: lançamento pendente dentro do ledger (poluiria saldos e relatórios); tabela de papéis genérica com permissões livres (excessivo para dois perfis); expor renda sempre aos participantes (viola o consentimento exigido na issue).

10. **Saldo do dependente:** as respostas de verba zeram valores e omitem metas para `DEPENDENT` (filtro único `EnvelopeService.canSeeBalance`); a verba sai de `allocated` e do saldo acumulado do histórico.
11. **Concorrência e remoção:** a decisão do pendente trava a linha (`PESSIMISTIC_WRITE`); remover o participante publica `ParticipantRemovedEvent` e o `sharing` rejeita os pendentes dele na mesma transação.
12. **Acerto:** recebimentos abatem até o fim de `to`; o `POST` de recebimento usa o mesmo período da consulta (padrão: mês corrente).

13. **Relatórios e recebimentos:** verbas em que a pessoa é `DEPENDENT` ficam fora dos relatórios (`LedgerService.visibleEnvelopes`), inclusive `expenses-by-purpose`, que deixa de contar até os gastos do próprio dependente nelas (o resumo do histórico mantém esses gastos em `consumption`; só o acumulado e o alocado pulam a verba); a validação do `POST` de recebimento abate todos os recebimentos da verba, sem corte por `to`, e o corpo está documentado no OpenAPI.

## Risks / Trade-offs

- Inferência de renda pela razão: mitigada pelo consentimento de uso explícito e texto claro.
- Revogar consentimento muda divisões já calculadas: divisão é sempre calculada na hora, nunca persistida; acertos passados continuam válidos porque `settlement_payment` guarda valores.
- Mudar perfil de `MEMBER` para `DEPENDENT` altera acertos retroativos do período; documentado no spec e a UI avisa.
- Escopo grande: as tasks são ordenadas por fatias entregáveis (perfis → consentimento → divisão → acerto → aprovação → clientes).

## Open Questions

- Nenhuma que bloqueie o início. Premissas registradas: sem gating por plano agora; mesada conta só gastos sem aprovação; a renda considerada é a `monthly_income` do mês do período.
