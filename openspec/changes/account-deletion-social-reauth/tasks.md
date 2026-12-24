# Tasks

## 1. OpenSpec, ADR e contrato

- [x] 1.1 Atualizar `openspec/specs/privacy/account-erasure/spec.md` e as specs de UI/handoff
- [x] 1.2 Escrever ADR-0052 de reautenticação OAuth (step-up) na exclusão
- [x] 1.3 Tipar o corpo de `DELETE /api/v1/privacy/account` e regenerar `docs/api/openapi.yaml`

## 2. Backend (TDD)

- [x] 2.1 Testes de domínio/serviço: senha válida/inválida; `reauthToken` válido, inválido, expirado, replay, outro usuário, outra sessão; contas com e sem senha
- [x] 2.2 Implementar migration, prova, finalidade `REAUTH` e consumo na exclusão
- [x] 2.3 Testes de API OAuth `REAUTH` (Google e GitHub, Web e handoff mobile): CSRF/`state`, vínculo usuário/sessão, rate limit
- [x] 2.4 Testes de Modulith (`ModularityTest`) e integração `TitularRightsApiIntegrationTest`

## 3. Web

- [x] 3.1 Painel em `/configuracoes` junto ao `DataExportPanel`: aviso, `EXCLUIR`, senha ou login social, logout após `204`
- [x] 3.2 Testes do fluxo e axe-core

## 4. Android

- [x] 4.1 Card na tela Mais junto ao `DataCopyCard` e métodos em `AndroidApiGateway`
- [x] 4.2 Testes de confirmação `EXCLUIR`, senha e login social

## 5. Verificação

- [x] 5.1 Rodar as verificações do README pertinentes (backend, web, mobile) e registrar comandos e resultados
