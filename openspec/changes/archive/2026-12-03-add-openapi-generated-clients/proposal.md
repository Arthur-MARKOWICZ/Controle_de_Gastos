# Proposal

## Why

Web, desktop, MCP e mobile consomem a API com tipos escritos à mão, e o
`docs/api/openapi.yaml` também é manual (49 paths contra 72 operações nos
31 controllers). Cada mudança de endpoint vira até quatro correções e a
divergência é silenciosa. Origem: issue #91 (NEG-009).

## What Changes

- O backend passa a **gerar** o contrato OpenAPI a partir do código (springdoc);
  `docs/api/openapi.yaml` vira snapshot gerado e commitado, revisável em PR.
- Um teste do backend compara o contrato gerado com o snapshot e reprova em
  caso de divergência; um modo de regeneração explícito atualiza o arquivo.
- O endpoint de documentação só existe em teste/desenvolvimento, nunca em produção.
- **Piloto no MCP**: os tipos do cliente HTTP do MCP passam a ser gerados do
  snapshot, e `mcp/src/api-client.ts` usa os tipos gerados nas rotas que já consome.
- `pull-request.yml` ganha verificação explícita do contrato (backend) e da
  geração de tipos (MCP).
- Novo ADR-0037 registra o contrato público e o processo de geração.

Fora do escopo: migrar web, desktop e mobile (changes seguintes; o mobile exige
Ktor e kotlinx-serialization, hoje ausentes); trocar a sessão/refresh do MCP;
alterar o comportamento de qualquer endpoint; cache, filas ou microserviços.

## Capabilities

### New Capabilities
- `quality/api-contract`: contrato OpenAPI gerado do código, snapshot versionado e reprovação por divergência.
- `mcp/typed-api-client`: o cliente HTTP do MCP usa tipos derivados do contrato, de modo que mudança incompatível de endpoint quebra a compilação.

### Modified Capabilities
- `quality/ci-verification`: o workflow de pull request passa a verificar o contrato e a geração de tipos do cliente piloto.

## Impact

- Backend: dependência springdoc (compatível com Spring Boot 4.1 / Java 25), anotações de DTOs e controllers onde o spec sair impreciso, teste de contrato, propriedades por perfil.
- `docs/api/openapi.yaml` e `docs/api/README.md`: snapshot gerado; primeiro diff grande (72 operações).
- MCP: devDependencies `openapi-typescript` e `openapi-fetch`, script de geração, `src/generated/`.
- CI: `.github/workflows/pull-request.yml`, `Makefile`.
- ADRs: novo 0037; respeita 0030 (cobertura) e 0023-mcp-cliente-rest-stdio (cliente REST stdio, atualizado no escopo de tipos).
