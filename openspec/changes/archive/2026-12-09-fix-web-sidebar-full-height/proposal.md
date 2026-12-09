# Proposal

## Why

Na Visão geral da web, em tela larga, a barra lateral de navegação não acompanha a rolagem: ao descer a página ela sobe junto e deixa um vão vazio embaixo, em vez de ocupar a altura toda da janela (issue #118). A causa provável é `html, body { overflow-x: hidden }` em `web/src/app/globals.css`, que transforma o `body` em contêiner de rolagem e quebra o `position: sticky` da sidebar.

## What Changes

- Trocar `overflow-x: hidden` por `overflow-x: clip` em `html` e `body`, mantendo o corte do transbordo horizontal sem criar contêiner de rolagem.
- Garantir, por requisito e teste, que a sidebar fica fixa na altura da janela em viewports largos, em qualquer página autenticada.

Fora do escopo: layout estreito (≤ 64rem) com a barra inferior, cliente desktop (Tauri), Android, qualquer mudança de conteúdo da Visão geral. Nenhum ADR é afetado.

## Capabilities

### New Capabilities

### Modified Capabilities
- `ui-web/app-shell`: novo requisito de que a navegação lateral permanece na altura total da janela durante a rolagem em viewport largo.

## Impact

- `web/src/app/globals.css` (duas regras `overflow-x`).
- `web/src/app/typography.test.ts` ou teste de CSS vizinho (guarda contra a regressão).
- Sem mudança de API, banco, dependências ou outros canais.
