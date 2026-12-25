# Proposal

## Why

A navegação web autenticada mistura cerca de 12 destinos (orçamento, carteira, MEI e agentes MCP). Quem chega para organizar o mês ou dividir gastos encontra um menu longo e nomes de marca divergentes. A issue #183 pede navegação enxuta, módulos avançados ocultos por padrão e identidade **Verbas** só na web.

## What Changes

- Marca **Verbas** no manifesto PWA, no service worker e no parágrafo inicial da política de privacidade (somente web).
- Persistência na conta (`identity`) das flags `carteira`, `business` e `agents`, padrão `false` para todos, sem auto-detecção. Migration Flyway `V53`.
- API autenticada `GET`/`PUT /api/v1/users/me/preferences`.
- Shell web: 8 destinos padrão; Carteira, Negócio e Agentes de IA só quando o módulo correspondente está ativo; seletor Orçamento | Patrimônio só com Carteira ativa ou em `/carteira`.
- Mobile `<= 64rem`: barra de 5 slots com agrupador **Mais** (bottom sheet), sem rolagem horizontal.
- Filtro **Compartilhadas** em `/verbas`, empty states e atalho do glossário; empty state de `/assinaturas` com link para Verbas.
- Seção **Módulos opcionais** em `/configuracoes`; acesso direto às rotas ocultas com aviso e **Mostrar no menu**.
- Glossário: termo **Acerto de contas**.
- Atualização de `DESIGN.md` (§1 e §3) e da spec `ui-web/app-shell`.

### Fora de escopo

- Mobile (KMP), desktop (Tauri) e MCP como produto (só tipos gerados do OpenAPI, ADR-0037).
- `TotpService.ISSUER`, `README.md`, linhas 77–78 de `PrivacyPolicy.tsx`.
- Renomear chaves técnicas (`controle-gastos-return-to`, `controle-gastos-auth`, config MCP).
- Auto-detecção de módulos a partir de dados já existentes.
- Onboarding, naming INPI/domínio, cache, filas ou microserviços.
- Novo ADR: o contrato público novo fica no módulo `identity` já existente; persistência aditiva sem mudar autenticação.

## Capabilities

### New Capabilities

- `identity/optional-modules`: preferências de módulos opcionais da conta autenticada.

### Modified Capabilities

- `ui-web/app-shell`: 8 destinos padrão, módulos opcionais, barra mobile com **Mais**.
- `ui-web/subscriptions`: empty state com atalho para Verbas.

## Impact

- **API**: `GET`/`PUT /api/v1/users/me/preferences`; snapshot OpenAPI e tipos MCP.
- **Web**: AppShell, configurações, verbas, assinaturas, glossário, rotas `/carteira`, `/negocio`, `/conta/agentes`.
- **ADRs**: ADR-0001 (monólito modular), ADR-0003 (privacidade), ADR-0030 (testes), ADR-0033 (PWA/SW), ADR-0034 (isolamento Carteira), ADR-0037 (OpenAPI), ADR-0040 (agentes), ADR-0049 (negócio).
- **Issue**: GitHub #183.
