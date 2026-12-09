# Tasks

## 1. Backend: persistência e regra da nota

- [x] 1.1 Escrever primeiro os testes da entidade `UserNote` (texto vazio válido, 2.000 aceito, 2.001 e nulo rejeitados) e ver falhar; implementar `UserNote` em `identity/domain` até passar com `./gradlew unitTest`
- [x] 1.2 Criar `V27__create_user_note.sql` (`user_id` PK com FK `ON DELETE CASCADE`, `text`, `updated_at`, `CHECK char_length <= 2000`) e `UserNoteRepository`; verificar com teste de integração que a migration sobe e o upsert funciona
- [x] 1.3 Teste falhando e depois `UserNoteService` (`current()` sem criar linha, `save(text)` com upsert e `Clock`); verificar com teste cobrindo nota ausente, substituição e limpeza

## 2. Backend: API, privacidade e contrato

- [x] 2.1 Teste de integração falhando e depois `UserNoteController` (`GET`/`PUT /api/v1/users/me/note`); cobrir sem sessão (401), nulo e 2.001 (400), Bruno nunca vê a nota de Ana e gravação de Bruno não altera a de Ana
- [x] 2.2 Teste falhando e depois ajustar `TitularRightsService`: exportar `userNote` só quando há linha e apagar `user_note` em `eraseFinancialData`; verificar exportação com e sem nota e exclusão da conta
- [x] 2.3 Garantir que o texto da nota não aparece em log nem em mensagem de erro; verificar revisando os pontos de log do serviço e do handler de erros
- [x] 2.4 Adicionar a linha de `user_note` em `docs/privacy/inventario-de-dados.md` (finalidade, retenção até a exclusão da conta, exportada) e regenerar `docs/api/openapi.yaml`; verificar que o teste de contrato (`quality/api-contract`) passa e `./gradlew check` fecha a cobertura

## 3. Web: card de anotações

- [x] 3.1 Adicionar `UserNoteDTO`, `getUserNote()` e `updateUserNote()` em `web/src/lib/api.ts` com teste em `api.user-note.test.ts`; verificar com `pnpm test`
- [x] 3.2 Teste falhando e depois o hook/lógica de autosave (debounce de 800 ms, estados `idle|saving|saved|error`, descarta resposta antiga, mantém o texto em erro, flush ao desmontar e em `pagehide`); verificar com testes usando timers falsos
- [x] 3.3 Implementar `web/src/components/HomeNote` (campo rotulado, `maxLength` 2000, contador, dica sem senhas, `role="status"`, erro com "Tentar novamente") com CSS módulo no padrão da `Dashboard`; verificar com `HomeNote.test.tsx` cobrindo os cenários de `ui-web/home-note`
- [x] 3.4 Encaixar `HomeNote` na `Dashboard.tsx` entre o `MonthSummary` e o grid de verbas, independente do mês; verificar com `Dashboard.test.tsx` (card aparece, trocar o mês não apaga o texto) e `accessibility.test.tsx`
- [x] 3.5 Rodar `pnpm lint` e `pnpm test:coverage` em `web/`; verificar que ficam verdes dentro do limite de cobertura

## 4. Android: card de anotações

- [x] 4.1 Adicionar `UserNoteContract.kt` (DTO) e o método no gateway em `Gateways.kt`; verificar com teste `jvmTest` do contrato JSON
- [x] 4.2 Teste falhando e depois `HomeNoteController` no padrão de `ReminderSettingsController` (debounce, estados, mantém texto em erro, flush ao sair); verificar com `./gradlew :shared:jvmTest`
- [ ] 4.3 Implementar o card "Anotações" em `MonthWorkspaceScreen` abaixo do resumo (limite 2.000 com contador, teclado sem cobrir o campo, 48dp, descrição para TalkBack); verificar com os testes de UI existentes e conferindo manualmente no Android
- [x] 4.4 Rodar a verificação do mobile do `make check`; verificar que compila e testa sem erro, sem declarar iOS testado

## 5. Integração

- [ ] 5.1 Conferir ponta a ponta: gravar no web e ler no Android com a mesma conta, e o inverso; verificar que o texto é o mesmo nos dois
- [ ] 5.2 Rodar `make check` e `openspec validate add-home-note --strict`; verificar que ambos passam

## Workflow follow-up

- Sincronizar os specs e arquivar a change depois da revisão humana.
- Commit é permitido; push e PR só com aprovação humana.
