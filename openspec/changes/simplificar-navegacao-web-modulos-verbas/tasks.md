# Tasks

## 1. Preferências de módulos (TDD)

- [x] 1.1 Escrever testes de domínio, serviço e API que falham para padrão `false`, PUT, 401, isolamento entre contas e corpo inválido
- [x] 1.2 Implementar migration `V53`, entidade, serviço, controller e apagar/exportar na exclusão do titular; verificar que os testes do 1.1 passam
- [x] 1.3 Regenerar `docs/api/openapi.yaml` e `mcp/src/generated/api.d.ts`

## 2. Shell e marca web

- [x] 2.1 Marca Verbas no manifesto, service worker e política (somente o parágrafo indicado)
- [x] 2.2 AppShell desktop e mobile com Mais, módulos opcionais e seletor de área
- [x] 2.3 Seção Módulos opcionais em Configurações e aviso nas rotas diretas

## 3. Verbas, assinaturas e glossário

- [x] 3.1 Filtro Compartilhadas, empty states e gatilho do glossário em `/verbas`
- [x] 3.2 Empty state de Assinaturas com link para Verbas
- [x] 3.3 Termo Acerto de contas no glossário
- [x] 3.4 ContextFilter oculto quando o módulo Negócio está desligado

## 4. Documentação e verificação

- [x] 4.1 Atualizar `DESIGN.md` (§1 e §3) e `openspec/specs/ui-web/app-shell/spec.md`
- [x] 4.2 Rodar `./gradlew check`, testes web, lint, cobertura, build e contrato OpenAPI
