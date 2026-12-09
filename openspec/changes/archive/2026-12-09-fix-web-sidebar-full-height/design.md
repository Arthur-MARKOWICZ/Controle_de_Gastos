# Design

## Context

`.sidebar` usa `position: sticky; top: 0; height: 100svh` (`AppShell.module.css`). `globals.css` declara `html, body { overflow-x: hidden }`: com `overflow` definido em `html` e `body`, o `body` deixa de propagar para a viewport e vira contêiner de rolagem (`overflow-y` computa para `auto`). Como ele cresce com o conteúdo, nunca rola, e o sticky passa a se referir a ele em vez da janela. Hipótese ainda não reproduzida no navegador; a primeira tarefa a confirma.

## Goals / Non-Goals

**Goals:**
- Sidebar fixa na altura da janela em qualquer página longa, viewport largo.
- Manter a ausência de rolagem horizontal.

**Non-Goals:**
- Mexer no layout ≤ 64rem, no desktop Tauri ou em estilos da Visão geral.

## Decisions

- **`overflow-x: clip` em `html, body`.** Corta o transbordo sem criar contêiner de rolagem, preservando o sticky. Alternativas: `overflow-x: hidden` só em `html` (funciona, mas deixa `body` frágil a futuras regras); remover a regra (reintroduz rolagem horizontal onde algum elemento transborda); trocar sticky por `position: fixed` (exige compensar a coluna do grid, mais código). `clip` tem suporte amplo nos navegadores atuais.
- **Teste por leitura de CSS.** jsdom não faz layout, então a guarda é um teste que lê `globals.css` e falha se `html` ou `body` voltarem a usar `overflow-x: hidden`, no padrão de `typography.test.ts`. A verificação visual fica manual.

## Risks / Trade-offs

- [Navegador sem suporte a `clip`] → o CSS ignora a declaração e a rolagem horizontal pode reaparecer; aceitável para os navegadores alvo, conferir no teste manual.
- [Causa real diferente da hipótese] → a tarefa 1.1 reproduz antes de editar; se não confirmar, voltar ao explore.
