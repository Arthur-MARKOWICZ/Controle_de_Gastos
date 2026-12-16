---
name: openspec-ship-change
description: Executa uma change do OpenSpec de ponta a ponta com subagentes - implementa, verifica, faz code-review (para se houver achado alto ou pior), sobe a aplicação e testa como usuário real (web no Chrome; desktop e mobile quando existirem), repete os testes antes do commit, e então faz sync, archive, commit e PR com CI. Qualquer WARNING, CRITICAL, achado alto ou teste que falhe para e devolve ao usuário. Use quando o usuário disser "openspec ship", "ship change", "implementa e abre o PR" ou pedir para tocar uma change inteira.
---

Leva uma change do OpenSpec da implementação até o PR, parando em qualquer sinal de problema.

**Entrada:** nome da change (ex.: `busca-por-palavra-chave`). Se omitido, rode `openspec list --json`; se houver só uma ativa use-a, senão pergunte qual.

## Alvos de teste deste repo

- **Web** (sempre): `make infra-up` (PostgreSQL), API (`.claude/launch.json`, config `api`, porta 8080) e `cd web && pnpm dev` (3000).
- **Desktop (Tauri)** (se a change tocar `desktop/`): rode `pnpm dev` em `desktop/` e teste a UI web do Tauri no Chrome; se precisar da janela nativa, `pnpm tauri dev` e controle por computer-use (screenshots). Se faltar `cargo`/WebKit, declare como não coberto.
- **Mobile Android** (se a change tocar `mobile/` ou o contrato da API): AVD `rotina_test` (API 37). Suba com `~/Android/Sdk/emulator/emulator -avd rotina_test -no-window -no-audio -no-snapshot -gpu swiftshader_indirect -memory 2048`, espere `sys.boot_completed`, rode `cd mobile && ./gradlew :androidApp:installDebug`. Confira em `androidApp/build.gradle.kts` a URL da API (emulador acessa o host em `10.0.2.2`). Rode também `./gradlew :shared:jvmTest`.

Só teste um alvo se a change o afeta; o que não puder ser testado (ferramenta ausente, emulador sem RAM) vai para "não coberto" no relatório e no PR. Nunca declare "testado" sem ter visto o resultado.

## Passos

1. **Pré-checagem**
   - `openspec list --json` com `root` não nulo; `openspec status --change "<nome>" --json`.
   - `git status`: se estiver em `main`, crie/troque para uma branch `feat/<nome>`. Se houver alterações não relacionadas, avise o usuário antes de seguir.

2. **Implementar (subagente)**
   - Dispare UM subagente `general-purpose` (nunca implemente no contexto principal). Prompt: invocar a skill `openspec-apply-change` para a change `<nome>`, fazer todas as tasks, marcar `[x]` em `tasks.md`, rodar os testes do projeto (os mesmos que o CI roda), **não commitar, não dar push, ficar na branch atual**, e reportar o que fez e o que não verificou.
   - Se o subagente reportar bloqueio, dúvida de design ou task não concluída → **PARE** e passe ao usuário.

3. **Verificar (subagente separado e independente)**
   - Outro subagente invoca `openspec-verify-change` para `<nome>` e roda os testes de fato (sem confiar em "cached"). Peça o relatório com CRITICAL / WARNING / SUGGESTION.
   - **CRITICAL ou WARNING** → PARE: mostre os achados (resumidos, com arquivo/linha) e pergunte o que fazer (corrigir via subagente, ignorar, ajustar spec).

4. **Code-review (subagente separado)**
   - Dispare um subagente que invoca a skill `code-review` (nível `high`) sobre o diff da branch contra `main`. Ele só reporta, não edita.
   - Classifique cada achado como crítico / alto / médio / baixo.
   - **Qualquer achado alto ou crítico** → PARE. Mostre-os ao usuário (arquivo, linha, cenário de falha) e espere ele analisar; **só continue o review/ship se o usuário mandar**. Não corrija sozinho.
   - Só médio/baixo → liste no relatório e no PR e siga.

5. **Teste como usuário real**
   - Suba a aplicação de verdade (stack local do repo, ver "Alvos de teste") e use-a como um usuário: percorra os cenários da spec da change (caminho feliz + ao menos um erro esperado + um caso de borda), com conta/dados de teste locais.
   - **Web:** use o Chrome do plugin (`mcp__claude-in-chrome__*`; carregue as tools com UM `ToolSearch`). Navegue, clique, preencha, e confira `read_console_messages` e `read_network_requests` (sem erros 4xx/5xx inesperados nem HTML no lugar de JSON). Se o Chrome não estiver disponível, use o navegador embutido (`mcp__Claude_Browser__*`) e avise.
   - **Desktop / Mobile:** conforme "Alvos de teste". Em Android use `adb install`, `adb shell input` e `uiautomator dump` (árvore de UI em texto) + `screencap`.
   - Registre, por cenário, o que foi feito e o resultado observado (guarde o roteiro: ele será repetido no passo 7).
   - Qualquer falha, erro de console ou comportamento diferente da spec → PARE e mostre ao usuário. Não "conserte até passar".
   - Ao terminar, derrube os servidores/emuladores que você subiu e não deixe dados de teste fora do ambiente local.

6. **Sync e archive**
   - Só chegue aqui com verify limpo, nenhum achado alto/crítico e testes de usuário ok. Invoque `openspec-sync-specs` e depois `openspec-archive-change` para `<nome>` (sem confirmação extra: os passos anteriores limpos são a autorização).

7. **Reteste antes do commit (regressão entre etapas)**
   - Depois do archive e antes de commitar, rode de novo os **mesmos** testes: a suíte completa do projeto (a do CI), `openspec validate` e o **mesmo roteiro** do passo 5 (web e demais alvos).
   - Compare com os resultados anteriores. Qualquer diferença (teste novo falhando, cenário que antes passava) → PARE e mostre ao usuário; houve regressão entre etapas.

8. **Commit**
   - `git add` apenas dos arquivos da change (código, testes, `openspec/`), sem segredos nem artefatos. Siga o estilo das mensagens recentes (`git log`): frase curta imperativa, terminando com a atribuição Co-Authored-By exigida pelo ambiente.

9. **PR e CI**
   - **Regra do projeto: nunca push/PR sem aprovação humana.** Antes de qualquer push, mostre o resumo (commit, verify, code-review, testes de usuário, sugestões) e **espere o "sim" do usuário no chat**. Sem aprovação, pare com o commit local feito.
   - Com aprovação: `git push -u origin <branch>` e `gh pr create` contra `main`, com o mesmo resumo; termine com a linha de atribuição do Claude Code.
   - Depois de abrir: `mcp__ccd_pr__get_status` e, se não reportar o PR, `bind_pr`. Acompanhe o CI com `gh pr checks <pr> --watch`; CI vermelho = pare e mostre o log.
   - Devolva o link do PR e o estado do CI. Não faça merge sem o usuário pedir.

## Regras

- Subagentes só implementam, verificam e revisam; sync, archive, commit, push e PR são feitos por você, depois de tudo limpo.
- Nunca faça push em `main` nem force push.
- Qualquer dúvida, falha de teste, verify sujo, achado alto no review ou teste de usuário falho = parar e perguntar. Não tente "consertar até passar" sem o usuário.
- Termine informando: o que foi feito, resultado de verify / code-review / testes de usuário / reteste, **o que não foi coberto** (ex.: alvo mobile sem emulador) e o link do PR com o estado do CI.
- Push e PR só com aprovação explícita do usuário (CLAUDE.md do projeto).
