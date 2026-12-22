# Proposal

## Why

A pessoa já cadastra recorrências, mas uma a uma, dentro de cada verba: não há onde ver quanto as assinaturas custam por mês, o que vence a seguir, o que aumentou ou o que se repete no histórico sem estar cadastrado. É a issue #145, parte do plano de monetização.

## What Changes

- Tela própria **Assinaturas** em web, Android e desktop: total mensal, lista, sugestões detectadas e calendário de contas a pagar.
- Assinatura é toda recorrência do tipo despesa (`EXPENSE`) das verbas próprias. Sem campo novo; aportes ficam fora.
- Detecção de cobranças repetidas no histórico, com sugestão que a pessoa aceita (vira recorrência) ou ignora (não volta).
- Alerta de reajuste quando uma ocorrência é confirmada com valor maior que o anterior.
- Alerta de conta a vencer na véspera (recorrências de despesa e gastos anuais).
- Duas preferências novas, desligadas por padrão: reajuste e conta a vencer.
- Ponto único de verificação premium no backend, liberando todos por enquanto.

**Fora do escopo:** cobrança, planos, pagamento e qualquer bloqueio real de usuário; restringir funções que já existem (recorrências continuam livres); MCP; push no Android e no desktop (o push é Web Push; neles o alerta aparece no app); detecção de cobranças não mensais; detecção por categoria, banco ou machine learning; aportes; iOS não é declarado como testado.

## Capabilities

### New Capabilities

- `ledger/subscriptions`: lista e total mensal, detecção, aceite e descarte de sugestões, reajuste e acesso premium.
- `ledger/bill-calendar`: contas a pagar de um mês com vencimento e situação.
- `ui-web/subscriptions`: tela Assinaturas na web.
- `ui-mobile/subscriptions`: tela Assinaturas no Android.
- `ui-desktop/subscriptions`: tela Assinaturas no desktop.

### Modified Capabilities

- `notifications/notification-preferences`: dois tipos novos e atualização compatível com clientes antigos.
- `notifications/event-alerts`: alertas de reajuste e de conta a vencer.

## Impact

- **API** (contrato novo, pede o ADR-0043): endpoints em `/api/v1/subscriptions`; campos opcionais em `/api/v1/notifications/preferences`; dois valores novos de `type` em `/api/v1/alerts`.
- **Backend**: módulos `ledger`, `notifications`, `identity` (porta premium) e `privacy` (exportação e exclusão); migration Flyway nova.
- **Clientes**: web, Android, desktop; tipos gerados do OpenAPI (web e MCP).
- **ADRs que restringem**: 0001 (monólito modular), 0006 (decimais), 0031 (recorrência só entra no saldo com confirmação), 0033 (Web Push e consentimento), 0037 (OpenAPI gerado). Sem cache, fila ou serviço novo.
- **Privacidade**: tabela nova de sugestões ignoradas; atualizar `docs/privacy/inventario-de-dados.md`.
