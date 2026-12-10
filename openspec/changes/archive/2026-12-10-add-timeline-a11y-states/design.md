# Design

## Context

`TimelineView` já tem skeleton (`role="status"`), erro com "Tentar novamente", vazio (com e sem filtro) e "Carregar mais" por cursor. `TimelineFeed` é remontado por `key` (`from|to|types|q`) a cada mudança de filtro, e o "Carregar mais" some do DOM quando `nextCursor` é nulo. O `HistoryPage` já calcula `canRegister` e `startRegister`. Ver proposal.md para motivação e fora de escopo.

Canais: só web muda. API, Android, desktop e MCP não mudam.

## Goals / Non-Goals

**Goals:**
- Anunciar resultado de filtro e de "Carregar mais" sem reler a lista.
- Foco previsível quando "Carregar mais" desaparece.
- Reusar `Button`, `Notice` e `startRegister`; nenhum componente novo.

**Non-Goals:**
- Ferramenta automática (`axe`), atalhos customizados, scroll infinito.

## Decisions

1. **A região live fica em `TimelineView`, fora do `TimelineFeed`.** O feed remonta a cada filtro, e uma região `aria-live` recém-montada com texto já dentro costuma não ser anunciada. `TimelineView` guarda `announcement` (string) e renderiza `<div aria-live="polite" aria-atomic="true" className={styles.srOnly}>`, uma classe visualmente oculta (conferir se já existe uma no projeto antes de criar). O feed recebe `onAnnounce(text)`. Alternativa: `aria-live` no próprio feed; descartada por reler a lista inteira e por remontar.
2. **Quando anunciar.** O feed chama `onAnnounce("")` ao montar (limpa a mensagem anterior, então o mesmo texto volta a ser anunciado) e `onAnnounce("N eventos")` / `"Nenhum evento encontrado"` quando a primeira carga termina. Depois de "Carregar mais" com sucesso chama `onAnnounce("N eventos carregados")`. Erro não anuncia: o `Notice` já tem `role="alert"`. O skeleton `role="status"` existente fica, mas a região fixa é a única que anuncia resultado, para não falar duas vezes.
3. **Plural por helper local** (`1 evento`, `N eventos`) em `timeline.ts`, testável sem DOM.
4. **CTA do vazio por prop opcional `onRegister`.** `HistoryPage` passa `canRegister ? startRegister : undefined`. `TimelineFeed` mostra "Registrar gasto" só no ramo vazio sem filtro e só com `onRegister`. Alternativa: `TimelineView` ler o contexto de permissão; descartada, a regra já vive na página.
5. **Foco ao esgotar o feed.** O `<h2>` do título ganha `tabIndex={-1}` e uma ref. Em `loadMore`, antes de atualizar o estado, guarda-se se o foco estava em "Carregar mais" (`document.activeElement` dentro do botão; o "ou botão `busy`" ficou obsoleto pela decisão 6, que não usa mais `busy`/`disabled`); se a resposta vier com `nextCursor` nulo, depois do render o foco vai ao título. Com `nextCursor` não nulo o botão continua no DOM e mantém o foco. Alternativa: mover o foco ao primeiro item novo; descartada por desorientar quem navega por teclado.
6. **Teclado e foco visível sem código novo na maioria dos casos**: os controles já são `button`/`input` nativos. A tarefa é verificar `:focus-visible` nos chips e no `Button` e corrigir só o que faltar. Se o `Button` com `busy` ficar `disabled`, ele perde o foco durante o carregamento; nesse caso usar `aria-disabled` em vez de `disabled` (checar a implementação antes). **Aplicado:** "Carregar mais" usa `aria-disabled`/`aria-busy` com `data-load-more`, sem `disabled`.
7. **Auditoria = testes de componente + passada manual.** Asserts por papel e nome acessível (`getByRole`) nos estados, e checagem de que a região live existe antes e depois da troca de filtro. A passada manual (Tab/Shift+Tab/Enter/Espaço e leitor de tela) é registrada no PR como lista de itens verificados.

## Risks / Trade-offs

- [Anúncio duplicado entre skeleton `role="status"` e região live] → Região live só fala ao fim da carga; o skeleton só existe durante ela.
- [Mesmo texto consecutivo não é reanunciado] → Limpar a região ao montar o feed (decisão 2).
- [Foco em botão `disabled` se perde no `busy`] → Decisão 6; coberto por teste de foco.
- [Teste automatizado não prova leitura real do leitor de tela] → Passada manual registrada no PR; aceito não ter `axe`.
