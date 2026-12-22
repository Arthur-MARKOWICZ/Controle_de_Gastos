# Proposal

## Why

Hoje a verba compartilhada (ADR-0026) é assimétrica: só o proprietário abastece e todo participante registra gastos sem controle. Casais e famílias precisam dividir o custo de forma justa, saber quem deve a quem e controlar gastos de quem tem menos autonomia (ex.: filho com mesada). Essas capacidades sustentam o plano pago (issue #143), cuja cobrança fica em outra issue.

## What Changes

- Regras de compartilhamento por verba: modo de divisão (`EQUAL` ou `INCOME_PROPORTIONAL`) e limite de aprovação de gasto.
- **Divisão proporcional à renda**: cada participante da divisão contribui com a mesma porcentagem da própria renda mensal para a meta de aporte da verba.
- **Consentimento de renda (LGPD)**: a renda de um participante só entra na divisão com consentimento explícito e revogável dele; o valor da renda só é exibido a outros participantes com um segundo consentimento, separado.
- **Acerto de contas**: saldo líquido por participante no período (pago − parte justa) e a lista mínima de transferências "quem deve quanto a quem"; o credor registra o recebimento, que abate o saldo.
- **Aprovação de gastos**: gasto de participante acima do limite da verba (ou do limite próprio do perfil) fica pendente, fora do ledger, até o proprietário aprovar ou rejeitar.
- **Perfis de participante**: `MEMBER` (comportamento atual + divisão e acerto) e `DEPENDENT` (só registra gasto, vê só os próprios lançamentos, limite por lançamento e mesada mensal próprios, fora da divisão e do acerto).
- Clientes: API (fonte das regras), web e Android. Alertas ao proprietário reaproveitam `notifications/event-alerts`.
- Migração Flyway nova, ADR-0041 e atualização do inventário de dados e do ADR-0026.

**Fora do escopo:** cobrança, planos e o bloqueio de acesso por plano (as funções ficam disponíveis a quem já usa compartilhamento até a issue de monetização); pagamento real entre pessoas (o acerto é só registro); aporte feito por participante no ledger (`CONTRIBUTION` continua só do proprietário); MCP e desktop; iOS não é declarado como testado.

## Capabilities

### New Capabilities
- `sharing/income-split`: regras de compartilhamento da verba e cálculo da divisão por renda ou igualitária.
- `sharing/income-consent`: consentimento explícito de uso e de exibição da renda do participante.
- `sharing/settlement`: acerto de contas do período e registro de recebimentos.
- `sharing/expense-approval`: gastos pendentes de aprovação por limite configurável.
- `sharing/participant-profiles`: perfis `MEMBER` e `DEPENDENT` com permissões, limite e mesada.
- `ui-web/shared-envelope-management`: telas web dos fluxos acima.
- `ui-mobile/shared-envelope-management`: telas Android dos fluxos acima.

### Modified Capabilities
- `sharing/participants-api`: listagem e convite passam a incluir o perfil; o `DEPENDENT` e o consentimento de renda alteram o que cada participante enxerga.

## Impact

- Backend: módulos `sharing` (serviços e controllers novos), `envelopes` (perfil e regras em `envelope_participant`/`envelope`), `ledger` (registro de gasto com checagem de aprovação e filtro de leitura por perfil), `income` (leitura de renda mensal só via contrato interno), `notifications` (novos eventos). Migração `V32`.
- ADRs: novo ADR-0041; ADR-0026 (papéis) é complementado, não contradito. `docs/privacy/inventario-de-dados.md` e OpenAPI regenerado (ADR-0037).
- Web (Next.js) e Android (KMP). Sem cache, fila ou microserviço.
