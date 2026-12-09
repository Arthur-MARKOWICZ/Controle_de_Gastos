# Proposal

## Why

A tela inicial mostra números e alertas, mas não há onde a pessoa deixar um
lembrete livre ("pagar IPTU dia 10", "revisar a fatura do cartão"). Hoje ela
precisa de um app de notas separado. A issue #116 pede um campo de anotação
fixo na home. Como o app existe no web e no Android, a nota precisa ser a mesma
nos dois: por isso fica guardada na API, por usuário.

## What Changes

- Nova nota de texto livre por usuário, guardada no backend (uma nota por
  conta, sem vínculo com mês ou verba).
- API `GET /api/v1/users/me/note` e `PUT /api/v1/users/me/note`. O `PUT`
  substitui o texto inteiro (última escrita vence), limite de 2.000 caracteres.
- Card "Anotações" na visão geral do web, com autosave e indicador de estado.
- Card "Anotações" na home do Android, com o mesmo comportamento.
- A nota entra na exportação do titular e é apagada na exclusão da conta.
- Contrato OpenAPI regenerado (ADR-0037).

## Capabilities

### New Capabilities
- `identity/home-note`: nota pessoal do usuário na API (leitura, gravação, limite, autorização, exportação e exclusão).
- `ui-web/home-note`: card de anotação na visão geral do web.
- `ui-mobile/home-note`: card de anotação na home do Android.

### Modified Capabilities

Nenhuma. Os requisitos de `ui-desktop/overview` e `ui-mobile/carteira` não mudam;
o card é um comportamento novo e próprio.

## Impact

- Backend: migration `V27__create_user_note.sql`, entidade, repositório, serviço e
  controller no módulo `identity`; `TitularRightsService` (exportar e apagar);
  `docs/privacy/inventario-de-dados.md`; `docs/api/openapi.yaml`.
- Web: `web/src/lib/api.ts`, novo componente em `web/src/components/` e uso em `Dashboard.tsx`.
- Android (KMP): contrato, gateway e card na home em `mobile/shared`.
- Sem dependência nova, sem cache, sem fila e sem módulo novo (a nota fica em `identity`, então não exige ADR).

## Fora do escopo

- Cliente desktop (Tauri) e MCP: ficam sem a nota neste corte.
- iOS: o código KMP é compartilhado, mas não declaramos teste sem macOS/Xcode.
- Várias notas, notas por mês, formatação rica, anexos, lembretes com data ou notificações.
- Notas compartilhadas com participantes de verbas.
- Merge ou controle de conflito entre dispositivos (vale a última escrita).
- Edição offline com sincronização posterior.

## ADRs

Nenhum ADR restringe a mudança além de ADR-0003 (privacidade desde a
concepção: a nota é dado pessoal e entra no inventário) e ADR-0037 (contrato
OpenAPI gerado do código). Nenhum precisa ser atualizado.
