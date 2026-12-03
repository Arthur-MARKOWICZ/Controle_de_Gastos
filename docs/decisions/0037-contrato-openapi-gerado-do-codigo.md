# ADR-0037: Contrato OpenAPI gerado do código

## Status

Aceito

## Data

2026-12-03

## Contexto

Web, desktop, MCP e mobile consomem a API com tipos escritos à mão, e
`docs/api/openapi.yaml` também era manual (49 paths contra 72 operações).
Cada mudança de endpoint exigia até quatro correções e a divergência era
silenciosa. O ADR-0023 (MCP cliente REST) e o ADR-0030 (cobertura) restringem
a mudança: o MCP continua cliente REST stdio e o código novo não reduz limites.

## Decisão

1. **O código do backend é a fonte do contrato.** O springdoc gera o documento
   OpenAPI de `/api/v1`; nada de editar `docs/api/openapi.yaml` à mão.
2. **`docs/api/openapi.yaml` é snapshot gerado e commitado**, revisável em PR.
   Regenerar: `make api-contract-regenerate`.
3. **Divergência reprova.** `ApiContractIntegrationTest` (parte do
   `backend-check`, também passo nomeado no PR) compara o contrato gerado com
   o snapshot, ignorando ordem de chaves.
4. **Endpoint de documentação só fora de produção.** `/v3/api-docs` fica
   desabilitado por padrão e é habilitado só nos testes; sem Swagger UI.
5. **Clientes derivam tipos do snapshot.** TypeScript: `openapi-typescript`
   (+ `openapi-fetch`); tipos gerados ficam commitados e o CI reprova se
   defasarem. Piloto: MCP. Web, desktop e mobile (Kotlin; exige Ktor e
   kotlinx-serialization) migram em changes seguintes.

## Alternativas consideradas

| Alternativa | Por que não |
|---|---|
| Contrato primeiro, mantido à mão | A deriva continua possível e o custo fica com o humano |
| Plugin Gradle do springdoc | Sobe a aplicação real com Postgres; o teste com Testcontainers já existe |
| Servir o contrato em produção | Superfície desnecessária |

## Consequências

- O primeiro snapshot gerado é um diff grande e único.
- DTOs e controllers recebem anotações pontuais onde o contrato sair impreciso.
- Controllers que leem o corpo como `JsonNode` aparecem no contrato com corpo genérico. Só as rotas do MCP (criar/editar verba, registrar lançamento) ganharam schema de requisição; cada migração de cliente documenta as rotas que consome.
- Mudar endpoint exige regenerar o snapshot e, nos clientes migrados, os tipos.
