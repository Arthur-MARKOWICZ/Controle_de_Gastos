# Proposal

## Why

A visão Linha do tempo da web já tem "Carregar mais", carregamento, erro e vazio (issues #123 e #124), mas ainda não é acessível por completo: trocar filtro ou carregar mais não é anunciado a leitores de tela, o foco se perde quando "Carregar mais" some e o vazio sem filtro não oferece ação. Issue #125, sub-issue da #115; "pronto" exige auditoria de acessibilidade sem pendência.

## What Changes

- Região `aria-live="polite"` fixa (fora do feed que remonta) que anuncia o resultado ao fim de cada carregamento: contagem de eventos ou "nenhum evento". Após "Carregar mais", anuncia quantos eventos entraram, sem mover o foco.
- Estado vazio sem filtros ganha a ação "Registrar gasto", só para quem pode registrar (mesma regra da página).
- Quando "Carregar mais" deixa de existir (fim do feed), o foco não pode cair no `body`: vai para o título da visão.
- Alvos de teclado e foco visível verificados nos controles da visão (chips, busca, "Carregar mais", "Tentar novamente", "Limpar filtros", "Registrar gasto").
- Auditoria de acessibilidade = asserts do Testing Library (papéis, nomes acessíveis, `aria-live`) + passada manual com teclado e leitor de tela registrada no PR.
- Mantém o texto "Tentar novamente" da spec (o protótipo diz "Tentar de novo").

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `ui-web/history-timeline`: o requisito "Timeline states" passa a exigir o CTA no vazio sem filtro; entram requisitos para os anúncios `aria-live` e para teclado e foco.

## Impact

- Web: `web/src/components/HistoryPage/TimelineView.tsx` (região live, prop opcional `onRegister`, foco), `HistoryPage.tsx` (passa `onRegister` só com `canRegister`), CSS do módulo e testes de componente.
- Backend e contrato da API: nenhuma mudança.
- Sem ADR novo, sem cache, sem dependência nova (sem `axe`). Sem conflito com ADR existente.

## Fora do escopo

- Ferramenta automática de acessibilidade (`axe`) no CI.
- Atalhos de teclado customizados (só navegação nativa por Tab/Enter/Espaço).
- Scroll infinito ou "Carregar mais" automático.
- Android, desktop e MCP; itens expansíveis e faixa de resumo (outras sub-issues).
