# Tasks

## 1. Decisão

- [x] 1.1 Escrever `docs/decisions/0042-prazo-de-meta-e-projecao-de-saldo.md` com contrato e fórmula; verificar que cita ADR-0006, 0015, 0022, 0031, 0037

## 2. Prazo da meta (backend, TDD)

- [x] 2.1 Testes falhando e depois cálculo de `deadline` em `envelopes/domain` (cenários de `envelopes/savings-deadline`: arredondamento, mês corrente, atingida, vencida, prazo passado, propósito errado); verificar com os testes de domínio
- [x] 2.2 Migration `V33`, campo na entidade, create/PATCH e resposta com `deadline`; verificar com teste de integração incluindo owner, participante (403/leitura) e terceiro (404)
- [x] 2.3 Incluir o prazo na exportação do titular e em `docs/privacy/inventario-de-dados.md`; verificar no `TitularRightsApiIntegrationTest`

## 3. Projeção (backend, TDD)

- [x] 3.1 Testes falhando e depois calculadora pura em `ledger/domain` com os números da spec `ledger/balance-projection` (sem `double`/`float`); verificar com testes de unidade
- [x] 3.2 Serviço e `POST /api/v1/projections` com validações, 409 sem renda, `no-store` e sem log de valores; verificar com teste de integração (400/403/404, verba de terceiro fora da conta, nada gravado)
- [x] 3.3 Regenerar o OpenAPI (ADR-0037) e os tipos dos clientes; verificar com `ApiContractIntegrationTest` e build de web, desktop e MCP

## 4. Web

- [x] 4.1 Prazo no formulário e no card de Metas; verificar em `MetasPage.test.tsx` (aporte necessário, vencida, participante sem edição)
- [x] 4.2 Componente de simulação em Metas com aviso, estados de erro/sem renda e rótulos; verificar com teste do componente e `accessibility.test.tsx`

## 5. Android

- [x] 5.1 Contrato e gateway com `deadline` e projeção; verificar com testes de serialização em `commonTest`
- [x] 5.2 Prazo em Metas e tela de simulação com aviso; verificar com testes do módulo `shared` e build do app Android

## 6. Integração

- [x] 6.1 Rodar as verificações do README.md e `graphify update .`; conferir na web o fluxo definir prazo → simular corte e aporte
