# ADR-0043: Assinaturas, contas a pagar e ponto premium

## Status

Aceito. Complementa o [ADR-0031](0031-lancamentos-recorrentes-com-confirmacao.md) e o
[ADR-0033](0033-notificacoes-web-push-e-lembrete-local.md).

## Data

2026-12-22

## Contexto

A issue #145 (plano de monetização) pede uma visão das assinaturas e das contas a
pagar. As recorrências já existem (ADR-0031), mas uma a uma, dentro de cada verba. Não
há plano pago nem cobrança.

## Decisão

- **Assinatura é a recorrência `EXPENSE`** das verbas próprias: sem entidade nova.
- **Sem módulo, cache ou fila novos.** Tudo fica no `ledger`; `notifications` consome
  dois eventos novos (`RecurringPriceIncreased`, `BillDue`) sem valores nem descrição.
- **Contrato.** `GET /api/v1/subscriptions`, `GET .../suggestions`,
  `POST .../suggestions/accept`, `POST .../suggestions/dismiss` e
  `GET .../calendar?month=AAAA-MM`; descrição só no corpo, nunca na URL; dinheiro como
  `{amount, currency}` (ADR-0006). `priceIncrease` e `billDue` são opcionais no `PUT` de
  preferências, para clientes antigos; `PRICE_INCREASE` e `BILL_DUE` são tipos novos em
  `/api/v1/alerts`, criados só com opt-in.
- **Sugestões** são calculadas na consulta, sobre 6 meses; só o descarte é gravado
  (migração V34).
- **Vencimento:** job diário às 09:00 de America/Sao_Paulo (e no arranque depois desse
  horário); índice único por conta e vencimento torna a repetição segura.
- **Premium:** `identity.application.PremiumAccess` é o único ponto de verificação; a
  implementação atual **libera todas as contas**. Quando negar, os endpoints respondem
  403 `PREMIUM_REQUIRED` e os alertas novos não são publicados; recorrências continuam
  livres. Cobrança e planos ficam para a issue de monetização, que troca a implementação.

## Consequências

- Quem liga os alertas na web e usa um APK antigo vê o texto errado até atualizar.
- O MCP não ganha ferramentas; só os tipos gerados mudam.
- Rollback: apagar os alertas dos tipos novos antes de voltar o código.
