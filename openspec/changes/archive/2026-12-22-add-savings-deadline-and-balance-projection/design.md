# Design

## Context

Motivação em proposal.md. Hoje `envelopes` tem `target_amount` sem prazo; recorrências vivem em `ledger` (só o owner, ADR-0031); o disponível é calculado por `LedgerService.availableFor`; a renda efetiva vem de `IncomeQuery`.

## Goals / Non-Goals

**Goals:** cálculo puro e testável em `Money`; um endpoint sem estado; regra só no backend.

**Non-Goals:** série mês a mês, cenários salvos, rendimento, módulo novo.

## Decisions

1. **Prazo por mês** (`target_month DATE NULL`, dia 1, CHECK só em `SAVINGS_TARGET`, migration `V33`). Dia exato não muda o cálculo mensal. Trocar o propósito limpa o campo, como o alvo. No PATCH, ausente mantém e `""` remove.
2. **`deadline` derivado, não persistido**, calculado em `envelopes/domain` a partir de alvo, disponível e hoje, e preenchido onde a resposta já calcula `available`. Alternativa de endpoint próprio: rejeitada, seria uma chamada por card.
3. **Projeção no módulo `ledger`** (calculadora em `domain`, serviço em `application`, controller em `web`): ele já depende de `envelopes` e `income` e é dono das recorrências. `reporting` exigiria ampliar a porta de leitura só para isso.
4. **`POST /api/v1/projections`**, `Cache-Control: no-store`, sem gravar. POST porque os ajustes são dados financeiros e não devem ir na query string. Corpo: `cuts[] {envelopeId, amount}` e `extraContributions[] {envelopeId, amount}`, ambos opcionais. Resposta: `guardado`, e para `baseline` e `scenario`: `monthlySurplus`, `freeAfterContributions`, `balance12`, `balance24`, `goals[] {envelopeId, name, monthlyContribution, balance12, balance24, reachMonth}` (nomes JSON em inglês: `savedAmount` para guardado).
5. **Fórmula "verbas como teto"** (decisão do usuário): `max(base, recorrências)` evita contar o aluguel duas vezes e faz o corte ter efeito. Alternativas "só recorrências" e "média real" rejeitadas (spec `ledger/balance-projection`).
6. **Ponto de partida = guardado em metas** (decisão do usuário).
7. **Contagem inclui o mês corrente**, igual ao `monthsLeft` do prazo: aportar exatamente `monthlyRequired` faz `reachMonth` coincidir com o prazo. `reachMonth` = mês corrente + teto(falta / aporte) − 1.
8. **Arredondamento explícito:** `monthlyRequired` e 1/12 do anual para cima (conservador). O corte limita-se à saída calculada da verba.
9. **Clientes:** web na página Metas (sem item novo de navegação); Android a partir de `Route.Goals`. Desktop/MCP só tipos regenerados.
10. **ADR-0042** registra o contrato novo e a fórmula.

## Risks / Trade-offs

- [Gasto variável fora de verba não entra] → aviso de projeção e texto que diz a base do cálculo.
- [Verba dividida por renda (ADR-0041) entra inteira na saída do proprietário] → conservador; descontar a parte dos participantes fica para depois.
- [Renda, metas ou recorrência já lançada no mês corrente contam de novo no mês 1] → aceito; `shortcut:` no código, rever se o erro incomodar.
- [Verba-base alta e gasto real menor deixa a projeção conservadora] → aceito.
- [N consultas de saldo, uma por meta] → poucas metas por usuário; sem cache.

## Migration Plan

`V33` só adiciona coluna anulável; backend sobe antes dos clientes. Rollback: voltar os clientes e o backend; a coluna fica sem uso.
