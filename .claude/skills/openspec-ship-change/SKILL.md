---
name: openspec-ship-change
description: Executa uma change do OpenSpec de ponta a ponta com subagentes - escreve os testes primeiro (TDD, sem rodar), implementa as tasks, roda a suíte uma vez, roda o verify e, se não houver WARNING nem CRITICAL, faz sync, archive, commit e abre o PR. Se houver WARNING ou CRITICAL, para e devolve ao usuário. Use quando o usuário disser "openspec ship", "ship change", "implementa e abre o PR" ou pedir para tocar uma change inteira.
---

Leva uma change do OpenSpec da implementação até o PR, parando se o verify não estiver limpo.

**Entrada:** nome da change (ex.: `busca-por-palavra-chave`). Se omitido, rode `openspec list --json`; se houver só uma ativa use-a, senão pergunte qual.

## Passos

1. **Pré-checagem**
   - `openspec list --json` com `root` não nulo; `openspec status --change "<nome>" --json`.
   - `git status`: se estiver em `main`, crie/troque para uma branch `feat/<nome>`. Se houver alterações não relacionadas, avise o usuário antes de seguir.

2. **Testes primeiro (subagente, TDD só na escrita)**
   - Dispare UM subagente `general-purpose` que invoca a skill `tdd-dev:tdd-dev` **apenas para escrever** os testes automatizados a partir dos cenários das specs da change (um por requisito/cenário relevante, nos padrões de teste do projeto).
   - **Não rode os testes agora**: não existe etapa "vermelho". Do TDD vale só "testes antes do código". Não commitar.
   - Esses testes são o alvo do passo 3; só devem ser alterados se contradisserem a spec.

3. **Implementar (subagente)**
   - Dispare UM subagente `general-purpose` (nunca implemente no contexto principal). Prompt: invocar a skill `openspec-apply-change` para a change `<nome>`, fazer todas as tasks, marcar `[x]` em `tasks.md`, **sem rodar a suíte a cada task** (no máximo um teste isolado para destravar algo).
   - **Ao terminar toda a implementação, rodar a suíte completa do projeto UMA vez** (todos os testes: backend, `tsc`, vitest, build web, `openspec validate`). Falhou → corrigir e rodar de novo.
   - **Não commitar, não dar push, ficar na branch atual**; reportar o que fez, o resultado da suíte e o que não verificou.
   - Se o subagente reportar bloqueio, dúvida de design ou task não concluída → **PARE** e passe ao usuário.

4. **Verificar (subagente separado e independente)**
   - Dispare outro subagente que invoca `openspec-verify-change` para `<nome>`. **Não reexecuta a suíte completa** (já rodou no passo 3, nesta mesma árvore); só roda um teste pontual se desconfiar de algo. Peça o relatório com as seções CRITICAL / WARNING / SUGGESTION.

5. **Decisão**
   - **CRITICAL ou WARNING presente** → NÃO faça sync/archive/commit/PR. Mostre ao usuário os achados (resumidos, com arquivo/linha) e pergunte o que fazer (corrigir via subagente, ignorar, ajustar spec). Fim.
   - **Só SUGGESTION ou nada** → siga. Liste as sugestões no PR.
   - Se corrigir código, rode a suíte completa **uma vez** de novo; refaça o verify só se a correção mudou comportamento coberto por spec.

6. **Sync e archive**
   - Invoque `openspec-sync-specs` e depois `openspec-archive-change` para `<nome>` (sem pedir confirmação extra, pois o verify limpo já é a autorização).

7. **Commit**
   - `git add` apenas dos arquivos da change (código, testes, `openspec/`), sem segredos nem artefatos. Siga o estilo das mensagens recentes (`git log`): frase curta imperativa, terminando com a atribuição Co-Authored-By exigida pelo ambiente.

8. **PR**
   - (regra do projeto: nunca push/PR sem aprovação humana) Antes de qualquer push, mostre o resumo (commit, verify, sugestões) e **espere o "sim" do usuário no chat**. Sem aprovação, pare com o commit local feito.
   - `git push -u origin <branch>` e `gh pr create` contra `main`, com resumo do que mudou, resultado do verify e SUGGESTIONs pendentes; termine com a linha de atribuição do Claude Code.
   - Depois de abrir: `mcp__ccd_pr__get_status` e, se não reportar o PR, `bind_pr`.
   - Devolva ao usuário o link do PR.

## Regras

- Subagentes só escrevem testes, implementam e verificam; sync, archive, commit, push e PR são feitos por você, depois do verify limpo.
- Push e PR só com aprovação explícita do usuário (CLAUDE.md do projeto).
- Nunca faça push em `main` nem force push.
- Qualquer dúvida, falha de teste ou verify sujo = parar e perguntar. Não tente "consertar até passar" sem o usuário.
- Termine informando: o que foi feito, o que o verify não cobriu (ex.: UI não vista no navegador) e o link do PR.
