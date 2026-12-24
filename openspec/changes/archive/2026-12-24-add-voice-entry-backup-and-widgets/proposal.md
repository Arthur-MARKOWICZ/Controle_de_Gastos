# Proposal

## Why

Registrar um gasto ainda exige abrir o app e preencher a folha à mão, e a pessoa não tem um jeito de guardar uma cópia própria dos dados. A issue #152 (plano de monetização) pede conveniência: voz, cópia dos dados e mais atalhos no Android.

## What Changes

- Lançamento por voz no Android ("gastei 32 no mercado ontem"): o app interpreta valor, verba e data e preenche a folha de lançamento. Nada é gravado sem confirmação.
- Atalhos no ícone do app: "Novo gasto" e "Gasto por voz".
- Widget novo de saldo: disponível das verbas de limite na tela inicial.
- Botão "Baixar cópia dos meus dados" no Android e na web, sobre `GET /api/v1/privacy/export`.
- A exportação passa a incluir o que hoje falta: rendas extras, acertos entre participantes e fechamentos de mês vistos.
- Correção: excluir a conta passa a apagar também rendas extras, fechamentos de mês vistos e alertas do titular, que hoje permanecem.
- Decisão de produto: **o plano grátis não limita o histórico por ora**. Nenhum gate novo; o `PremiumAccess` (ADR-0043) não muda.

Fora do escopo: lançamento por WhatsApp; restaurar/importar a cópia; limite de histórico e cobrança; microfone no widget; widget e voz no iOS; desktop e MCP; backup de infraestrutura do banco (DB-004).

## Capabilities

### New Capabilities

- `ui-mobile/voice-entry`: ditado, interpretação da frase e pré-preenchimento da folha.
- `privacy/data-export`: conteúdo da cópia dos dados do titular e como ela é baixada no Android e na web.
- `privacy/account-erasure`: o que a exclusão da conta apaga e o que preserva.

### Modified Capabilities

- `ui-mobile/home-screen-shortcuts`: ganha atalhos no ícone e widget de saldo (requisitos novos).

## Impact

- Mobile: `shared` (interpretação da fala, `EntrySheet`, tela Mais), `androidApp` (reconhecimento de fala do sistema, atalhos, widget Glance).
- Backend: `privacy/TitularRightsService` (chaves novas no JSON, compatível; exclusão completa). Sem migração.
- Web: botão de download.
- Sem dependência, cache, fila ou serviço novo; sem permissão nova no Android.
- ADRs: restringem ADR-0004 (Android primeiro), ADR-0006 (dinheiro), ADR-0023 (direitos do titular) e ADR-0043 (premium). Novo ADR-0050 registra voz pelo reconhecedor do sistema, valores no widget e histórico sem limite. `docs/privacy/inventario-de-dados.md` é atualizado.
