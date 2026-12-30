# Design

## Context

Motivação em proposal.md. Pontos do código atual que moldam a solução:

- `Money` é fixo em BRL e `MoneyJpaConverter` lê uma única coluna, sem moeda. `ledger_entry`, `pending_expense` e `settlement_payment` guardam só `amount`.
- As somas ignoram moeda. As que atravessam verbas são `sumHistory` e `findActiveHistory` (`LedgerEntryRepository`), `historySummary` (`LedgerService`), `ReportingService` e `PremiumReportService`. As demais (`sumAmountUpTo`, `sumExpensesByAuthor` etc.) são por verba.
- `LedgerService.availableAt` devolve zero para mês anterior à criação da verba e usa o mês consultado, o que não serve ao total da viagem.
- `ledger` depende de `envelopes`, e `sharing` depende dos dois. `envelopes` conhece os outros só por portas (`AvailableBalanceQuery`, `PendingApprovalCounter`).
- `MonthlyCommittedAllocation` usa `baseAmount`; base zero já não compete com a renda.
- `SplitService` calcula o acerto dentro de uma verba. Com uma moeda por verba, a aritmética vale sem mudança.
- Clientes formatam e enviam BRL fixo (`formatBRL`, `Money.toBrl`, `"BRL"` literal).

## Goals / Non-Goals

**Goals:** tornar impossível somar moedas por engano; reaproveitar lançamento, compartilhamento e acerto; manter o comportamento das verbas atuais.

**Non-Goals:** um tipo monetário multimoeda genérico; tabela de câmbio; módulo novo.

## Decisions

1. **Propósito novo `TRAVEL`.** Reusar `SAVINGS_TARGET` ou `LIMIT` exigiria exceções em alvo obrigatório, reinício mensal, metas, projeção e fechamento.

2. **A moeda pertence à verba** (`envelope.currency`), não ao lançamento. Como a moeda trava no primeiro lançamento, a do gasto é sempre a da verba, e não há como divergirem. Alternativas:
   - moeda em cada lançamento: permitiria várias moedas por viagem, o que está fora do escopo, e obrigaria toda soma por verba a agrupar;
   - `Money` com moeda: é o modelo mais seguro, mas o conversor JPA de uma coluna e centenas de usos de `Money.brl` tornariam a mudança muito maior que a funcionalidade.

3. **`Money` continua sendo o valor decimal de duas casas.** A moeda da resposta vem da verba, nunca de `Money.currency()`, em qualquer DTO ligado a uma verba. O ADR-0056 registra essa regra e que a escolha deve ser revista se surgir uma segunda funcionalidade multimoeda.

4. **Moedas em `EnvelopeCurrency`** (enum fechado em `envelopes/domain`), só com duas casas. JPY, CLP e PYG não têm centavos: aceitá-las permitiria valores e partes de acerto inexistentes. CHECK no banco espelha a lista.

5. **Isolamento por um único predicado**, `Envelope.countsInBrlTotals()`. As consultas que atravessam verbas filtram por moeda no SQL ou pelo predicado, e ganham uma variante agrupada por moeda para `foreignTotals`. Um teste de arquitetura de dados cobre cada total com uma viagem em EUR: um consumidor novo sem filtro deve quebrar um cenário da spec.

6. **Total da viagem é próprio, não `availableAt`.** `spentAmount` soma todos os `EXPENSE` ativos, sem recorte de mês. `available` da resposta é `planejado − gasto` (ou `0.00` sem planejado), para clientes que só leem esse campo. Viagens ficam fora de `accumulatedBalance`, porque planejado não é dinheiro guardado.

7. **Contrato.** `currency` no topo de toda verba e, em viagens, um objeto `travel` com `plannedAmount`, `spentAmount`, `remainingAmount`, `exceededAmount`, `startDate`, `endDate` e `currencyLocked`, tanto em `/envelopes` quanto em `/ledger/summary`. No PATCH, campo ausente mantém e `null` remove. Trocar a moeda com planejado exige enviar o novo planejado ou `null` no mesmo pedido, para não reinterpretar o número.

8. **Trava de moeda com bloqueio de linha.** Trocar a moeda e registrar gasto (ou pendência) em viagem obtêm bloqueio pessimista na linha da verba, padrão já usado em `PendingExpenseRepository`. `@Version` não basta, porque inserir lançamento não altera a verba. `envelopes` consulta a existência de lançamentos por uma porta nova, implementada pelo `ledger`, e as pendências por `PendingApprovalCounter`. Lançamento excluído e pedido de gasto rejeitado também travam, porque continuam visíveis no histórico, nas aprovações e na exportação. Limites e mesadas precisam ser removidos antes da troca, para o número não valer em outra moeda.

9. **Moeda divergente é recusada** (`400 CURRENCY_MISMATCH`), inclusive de clientes antigos que enviam `BRL` fixo. Evita gravar 50 reais como 50 euros.

10. **Compartilhamento reaproveitado.** `splitMode` proporcional é recusado no domínio. No acerto, `TRAVEL` sem `from`/`to` usa todos os gastos e todos os recebimentos, na consulta e no registro. Convites, perfis, limites e mesada não mudam; valores são lidos na moeda da verba.

11. **Alerta reaproveita `NEGATIVE_BALANCE`.** O alerta é único por verba e `reference_month`; em viagem, a referência é sempre o mês de criação da verba, para que gastos em outro mês resolvam o mesmo alerta. Mudança de planejado publica um evento de `envelopes`, e o `ledger` recalcula a transição. Um tipo novo exigiria preferência nova em todos os clientes sem ganho.

12. **Clientes.** Web: seção "Viagens" em `/verbas`, sem item novo de navegação. Android: seção na lista de verbas. Ambos formatam pela moeda recebida, a partir de string decimal e sem ponto flutuante no Android. Desktop e MCP só exibem e lançam. Widgets do Android omitem viagens em outra moeda.

## Risks / Trade-offs

- [Alguma soma esquecida mistura moedas] → predicado único, inventário no Context e um cenário por total.
- [Desenvolvedor usa `Money.currency()` e responde BRL para uma viagem em EUR] → testes de contrato com viagem em EUR em cada endpoint que devolve valor; regra no ADR.
- [App Android antigo mostra viagem em euro com "R$"] → não pode ser corrigido no servidor sem quebrar o contrato. O lançamento é recusado (decisão 9), então o erro é só visual. Publicar o Android antes de divulgar a funcionalidade.
- [Viagem arquivada não permite consultar o acerto, regra atual das verbas] → aviso na confirmação; reabrir viagem fica para depois.
- [Pessoa espera que a viagem reduza o "livre" do mês] → texto no formulário e no glossário.
- [Viagem em BRL reduz o saldo líquido do resumo do período, embora não mude o não alocado] → coerente: o primeiro mede o que foi gasto, o segundo o que foi planejado.
- [Destinos comuns como Chile, Paraguai e Japão ficam sem moeda própria] → a pessoa pode usar BRL ou USD; suporte exige rever a escala monetária.

## Migration Plan

1. `V54` (expandir): amplia `envelope_purpose_check` e `envelope_financial_configuration_check`; adiciona `currency VARCHAR(3) NOT NULL DEFAULT 'BRL'`, `planned_amount NUMERIC(19,2)`, `start_date` e `end_date` anuláveis, com CHECK de que planejado, datas e moeda diferente de BRL só existem em `TRAVEL`. Confirmar o número livre ao implementar.
2. Publicar o backend, depois web, Android, desktop e MCP.
3. Rollback: reverter os clientes primeiro. Se já houver viagens, o backend anterior não lê `TRAVEL` e falharia ao listar verbas; nesse caso, corrigir para frente em vez de voltar o backend.
