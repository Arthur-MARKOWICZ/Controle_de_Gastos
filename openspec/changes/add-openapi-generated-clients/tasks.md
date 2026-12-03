# Tasks

## 1. ADR e dependências do backend

- [x] 1.1 Escrever `docs/decisions/0037-contrato-openapi-gerado-do-codigo.md` (contexto, decisão código-primeiro, regeneração, endpoint fora de produção, ordem de migração). Verificação: arquivo existe, Status e Data preenchidos, referencia ADR-0023-mcp e ADR-0030.
- [x] 1.2 Confirmar a versão do springdoc compatível com Spring Boot 4.1.1 / Java 25 e adicioná-la em `backend/build.gradle.kts`. Verificação: `./gradlew compileJava` passa.
- [x] 1.3 Desabilitar o endpoint de documentação e o Swagger UI no `application.yaml` base e habilitar só no perfil de teste. Verificação: teste sem o perfil de teste recebe 404 em `/v3/api-docs`.

## 2. Contrato gerado e teste de divergência (TDD)

- [x] 2.1 Escrever o teste de contrato falhando (`ApiContractIntegrationTest`): obtém `/v3/api-docs.yaml` e compara, normalizado, com `docs/api/openapi.yaml`. Verificação: reprova com mensagem que cita o comando de regeneração.
- [x] 2.2 Implementar o modo de regeneração (`-Dopenapi.regenerate=true` e alvo `make api-contract-regenerate`) e gerar o primeiro snapshot. Verificação: segundo run do teste passa sem regenerar.
- [x] 2.3 Revisar o snapshot por controller: dinheiro como string decimal + `BRL`, `ProblemDetail` nos erros, enums e nulabilidade; anotar DTOs/controllers onde sair impreciso. Verificação: 72 operações = 72 mappings; só as rotas do MCP ganham schema de requisição (os demais corpos `JsonNode` ficam genéricos, ver ADR-0037) e nenhum campo monetário numérico.
- [x] 2.4 Teste de produção: sem o perfil de teste o contrato não é servido. Verificação: teste passa.
- [x] 2.5 Atualizar `docs/api/README.md` (snapshot gerado, não editar à mão, como regenerar) e o link no `README.md`. Verificação: leitura dos dois arquivos.

## 3. MCP como cliente piloto

- [x] 3.1 Adicionar `openapi-typescript` e `openapi-fetch` (versões exatas) e o script `gen:api` em `mcp/package.json`; gerar `mcp/src/generated/api.d.ts`. Verificação: `pnpm gen:api` não produz diff após o commit.
- [x] 3.2 Teste falhando: o cliente usa tipos gerados e preserva refresh em 401 com `fetchImpl` injetado. Verificação: teste existente de refresh continua verde após a migração.
- [x] 3.3 Migrar `mcp/src/api-client.ts` para tipos gerados (fallback só-tipos do design: `requestJson` e a sessão permanecem; `openapi-fetch` não foi adotado) nas rotas de envelopes, lançamentos, histórico, resumo e `users/me`; remover tipos manuais duplicados. Verificação: `pnpm typecheck`, `pnpm test` e `pnpm test:coverage` (limite do ADR-0030) passam.
- [x] 3.4 Provar a quebra por divergência: renomear temporariamente um campo no snapshot, regenerar e confirmar que `pnpm typecheck` reprova; reverter. Verificação: saída do typecheck registrada na descrição do PR.

## 4. CI

- [x] 4.1 Adicionar `make api-contract-check` e o passo "Verificar contrato OpenAPI" ao job `backend` de `.github/workflows/pull-request.yml`. Verificação: alterar um endpoint sem regenerar faz o passo reprovar localmente.
- [x] 4.2 Adicionar ao job `mcp` o passo de geração com `git diff --exit-code mcp/src/generated`. Verificação: editar o snapshot sem regenerar faz o passo reprovar localmente.
- [x] 4.3 Atualizar `openspec/specs` via sync na arquivação e rodar as verificações do README (backend, MCP) e `graphify update`. Verificação: `make backend-check` e `pnpm test` do MCP verdes.
