# Proposal

## Why

Metas de acumulação (`SAVINGS_TARGET`) têm valor-alvo mas não têm prazo, e o app não responde "quanto preciso aportar por mês?" nem "o que muda se eu cortar uma verba?". Issue #144, parte do plano de monetização.

## What Changes

- Meta de acumulação ganha prazo opcional (`targetMonth`, `YYYY-MM`); a API devolve o aporte mensal necessário e a situação do prazo.
- Novo endpoint de projeção, sem estado: saldo em 12 e 24 meses, a partir do guardado em metas, da renda fixa vigente, das verbas e das recorrências.
- Simulação "e se?": cortar verbas `LIMIT`/`FIXED` e aumentar o aporte mensal de metas, comparando com o cenário atual.
- Web e Android: prazo da meta e tela de simulação, com aviso de que é projeção, não promessa nem recomendação.
- Migration expand-only, ADR-0042 (contrato público), inventário de dados e OpenAPI atualizados.

## Capabilities

### New Capabilities
- `envelopes/savings-deadline`: prazo da meta de acumulação e aporte mensal necessário.
- `ledger/balance-projection`: projeção de saldo e simulação de cenários.
- `ui-web/balance-projection`: prazo e simulação na web.
- `ui-mobile/balance-projection`: prazo e simulação no Android.

### Modified Capabilities

Nenhuma.

## Impact

- Backend: módulos `envelopes` e `ledger`; coluna `envelope.target_month`; `POST /api/v1/projections`.
- Clientes: web (página Metas) e Android; desktop e MCP só recebem os tipos regenerados do contrato.
- ADRs que restringem: 0006 (dinheiro), 0015 (`SAVINGS_TARGET`), 0022 (saldo mensal), 0031 (recorrências), 0037 (OpenAPI). Novo: 0042.
- Sem cache, fila ou serviço novo.

## Fora do escopo

- Telas no desktop e ferramentas MCP.
- Salvar, nomear ou compartilhar cenários.
- Juros, rendimento, inflação, investimentos, rendas extras e reajustes.
- Prazo ou simulação para `GOAL` (meta de aporte mensal).
- Média de gasto real como base da projeção.
- Notificações de prazo e paywall/plano pago.
- Declaração de validação em iOS.
