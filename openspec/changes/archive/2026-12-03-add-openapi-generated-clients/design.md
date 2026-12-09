# Design

## Context

O backend é Spring Boot 4.1.1 / Java 25 (Gradle Kotlin DSL), sem springdoc. O
`docs/api/openapi.yaml` é manual e defasado. O MCP (`mcp/src/api-client.ts`,
411 linhas em `server.ts`) usa tipos próprios e um `rawFetch` com sessão,
refresh em 401 e `fetchImpl` injetável para testes. O CI já tem um job por
módulo; `make backend-check` roda a suíte completa com Testcontainers.
Motivação em proposal.md.

## Goals / Non-Goals

**Goals:**
- Código do backend como fonte única do contrato; snapshot revisável em PR.
- Divergência detectada no CI, sem depender de disciplina humana.
- Um cliente (MCP) migrado de ponta a ponta como prova do processo.

**Non-Goals:**
- Migrar web, desktop e mobile (mobile: Ktor + kotlinx-serialization ainda não existem no KMP).
- Cobrir 100% dos schemas com exemplos/descrições ricas.
- Mudar autenticação, formato de erro ou qualquer comportamento de endpoint.

## Decisions

1. **Código primeiro (springdoc), snapshot commitado.** Alternativa: contrato
   primeiro, mantido à mão, validado contra o código. Rejeitada: a deriva
   continua possível e o custo de manutenção fica com o humano.
2. **Teste de contrato em vez de plugin Gradle.** Um teste `*IntegrationTest`
   sobe o contexto (como os demais), lê o documento em `/v3/api-docs.yaml` via
   MockMvc e compara com `docs/api/openapi.yaml`. Com `-Dopenapi.regenerate=true`
   (ou tarefa Gradle `openapiRegenerate`) ele sobrescreve o snapshot. Alternativa:
   plugin `springdoc-openapi-gradle-plugin`, que precisa subir a aplicação real
   com Postgres. Rejeitada: mais peças, mais lento, e o Testcontainers já está pronto.
3. **Comparação normalizada.** Comparar após parse (YAML ordenado por chave)
   para não reprovar por ordem ou espaços; a mensagem de falha cita o comando
   de regeneração.
4. **Endpoint desligado em produção.** `springdoc.api-docs.enabled=false` no
   `application.yaml` base e `true` apenas no perfil de teste; Swagger UI
   desabilitado. Evita expor superfície em produção.
5. **MCP: `openapi-typescript` + `openapi-fetch` sobre o `rawFetch` existente.**
   Os tipos vão para `mcp/src/generated/api.d.ts` (commitado, script
   `pnpm gen:api`). O `createClient` do `openapi-fetch` recebe um `fetch`
   customizado que delega ao `rawFetch`, preservando refresh em 401, `fetchImpl`
   dos testes e ausência de log de segredos. Alternativa: só tipos, mantendo
   `requestJson`. É o fallback se o `openapi-fetch` conflitar com a sessão; os
   requisitos continuam valendo, pois exigem tipos derivados e não a lib.
6. **Verificação no CI.** Job `backend`: passo nomeado "Verificar contrato OpenAPI"
   (`make api-contract-check`, só o teste de contrato, falha rápida). Job `mcp`:
   passo que roda `pnpm gen:api` e `git diff --exit-code mcp/src/generated`.
7. **ADR-0037** registra: código como fonte, snapshot gerado, regras de
   regeneração, endpoint só fora de produção e ordem de migração dos clientes.

Canais: API e MCP no escopo; web, desktop e Android ficam fora e reusarão o mesmo snapshot.

**Ajuste na implementação:** o MCP adotou só `openapi-typescript` (fallback da decisão 5); `openapi-fetch` ficou de fora porque `requestJson` já concentra sessão/refresh e os testes injetam `fetchImpl`. Rotas com corpo `JsonNode` só ganham schema de requisição quando o cliente que as consome migra (MCP: verbas e lançamento).

## Risks / Trade-offs

- [Primeiro snapshot grande (72 operações)] → revisar por controller/tag; o diff é um evento único.
- [Spec gerado impreciso para `MoneyDTO`, `ProblemDetail`, enums, nulabilidade] → anotar DTOs/controllers pontualmente e travar com o próprio snapshot.
- [Versão do springdoc compatível com Boot 4.1 / Java 25] → verificar a versão suportada antes de fixar; se não houver, usar `springdoc` mais recente compatível ou `spring-boot-starter` oficial equivalente, registrando no ADR.
- [Teste de contrato depende de Docker] → já é o caso de `make backend-check`; o passo dedicado roda no runner do job backend.
- [Cobertura JaCoCo / ADR-0030] → o código novo é só configuração; manter exclusões explícitas se houver.
- [Dependência nova no MCP] → só devDependencies; `openapi-fetch` é runtime pequeno e fixada por versão exata.

## Migration Plan

1. ADR + dependência + propriedades por perfil.
2. Teste de contrato e primeira geração do snapshot.
3. Migração do MCP e verificação no CI.
Rollback: reverter o change; nenhum dado nem endpoint muda.
