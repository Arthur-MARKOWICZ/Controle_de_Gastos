# Tasks

## 1. Decisão e documentos

- [x] 1.1 Escrever `docs/decisions/0057-divisao-de-renda-e-verbas-em-lote.md` (contrato, divisão salva, atomicidade, percentual sobre o disponível, alternativas do design); verificar que cita ADR-0006, 0028, 0037, 0038 e 0049
- [x] 1.2 Atualizar `docs/privacy/inventario-de-dados.md` com `budget_split` e `budget_split_part`; verificar que todas as colunas da `V56` estão listadas

## 2. Backend (TDD)

- [x] 2.1 Migration `V56`; verificar com teste de integração os CHECKs de percentual e o cascade das partes
- [x] 2.2 Testes falhando e depois `GET /api/v1/envelopes/budget-split`: renda ausente, com e sem verbas, gasto anual, verba de negócio separada, participante e sem sessão
- [x] 2.3 Testes falhando e depois `POST` com criação atômica: modelos, parcial, acima de 100%, acima do disponível, verba inválida no lote, renda ausente, verbas existentes intactas; verificar que nada é gravado em cada recusa
- [x] 2.4 `expectedAvailable` e trava por proprietário; verificar `BUDGET_SPLIT_STALE` e um teste de duas confirmações concorrentes
- [x] 2.5 Divisão salva por proprietário, substituída na confirmação; verificar isolamento entre usuários

## 3. Privacidade (TDD)

- [x] 3.1 Incluir a divisão na exportação e na exclusão da conta; verificar em `TitularRightsApiIntegrationTest`, inclusive terceiro

## 4. Contrato

- [x] 4.1 Regenerar OpenAPI e tipos dos clientes; verificar com `ApiContractIntegrationTest` e a compilação de web, desktop e MCP

## 5. Web

- [x] 5.1 Testes falhando e depois o cálculo das partes em centavos, sem ponto flutuante, e as definições dos modelos; verificar os exemplos das specs
- [x] 5.2 Página `/verbas/dividir`: modelo, percentuais e revisão com quebra em várias verbas, aviso educativo, divisão salva e `BUDGET_SPLIT_STALE`; verificar com testes de componente e `accessibility.test.tsx`
- [x] 5.3 Entradas em `/verbas` e convite após salvar a renda; verificar com e sem verbas, recusa do convite e `page-titles.test.ts`

## 6. Android

- [x] 6.1 Testes falhando e depois o cálculo das partes, contrato e gateway; verificar em `commonTest` e `AndroidApiGatewayTest`
- [x] 6.2 Tela do fluxo e rota; verificar com testes de UI do `shared` (exemplo 60/20/10/10, acima de 100%, quebra de parte, voltar sem criar, 360 dp)
- [x] 6.3 Entradas na lista de verbas e após salvar a renda; verificar com e sem verbas

## 7. Verificação

- [x] 7.1 Rodar as verificações do `README.md` para backend, web e Android; registrar o que não pôde ser verificado (iOS)

## Registro da verificação

- Passaram: backend `check`, web (lint, `tsc`, `test:coverage`, build), MCP (`check:api`, testes, build), desktop
  (testes e build), `make mobile-check` e `openspec validate`.
- Web e desktop rodaram com `NODE_OPTIONS=--no-experimental-webstorage` (Node 26 local; o CI usa 24).
- Não verificado: iOS; UI no navegador e no emulador; `cargo test` do desktop (sem `cargo`); `make e2e`.
- `make deploy-check` falha em 2 casos de `montar-pacote.sh` (`infra/`, não alterado por esta change).
