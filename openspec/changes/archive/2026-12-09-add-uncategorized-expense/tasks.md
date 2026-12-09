# Tasks

## 1. Backend: verba de sistema

- [x] 1.1 Escrever testes de domínio falhando para `Envelope.isSystem()` e para a recusa de rename, alteração financeira e arquivamento; implementar e ver `./gradlew test` verde nesses testes.
- [x] 1.2 Migração V27 (`system_kind` + índice único parcial) e mapeamento JPA; verificar com o teste de migração/integração existente subindo o schema.
- [x] 1.3 Teste falhando e implementação de `EnvelopeService.getOrCreateUncategorized()` (criação, repetição, dois usuários distintos, corrida com releitura); testes verdes.
- [x] 1.4 Recusar adicionar participante à verba de sistema; teste de serviço verde.
- [x] 1.5 `PUT /api/v1/envelopes/uncategorized` no `EnvelopeController` com handler de erro; teste de controller cobre 200 idempotente, 401 e recusa de arquivar/editar como 409/422.
- [x] 1.6 Suprimir alertas de limite para verba de sistema; teste em `notifications` mostra que gasto não cria alerta.
- [x] 1.7 Teste de integração: gasto `"12.50"` na verba de sistema aparece no histórico/pesquisa com saldo `"-12.50"`, terceiro recebe não encontrado, e mover o gasto para outra verba zera a origem.
- [x] 1.8 Atualizar o OpenAPI e documentar o endpoint; verificar que o check de contrato (`quality/api-contract`) passa.

## 2. Android

- [x] 2.1 Regenerar o cliente da API e verificar que o módulo compila.
- [x] 2.2 Teste falhando e implementação da opção fixa "Sem categoria" na folha de lançamento (sem prévia de saldo; selecionada por padrão quando não há verba de gasto); teste de estado/ViewModel verde.
- [x] 2.3 Fluxo de confirmação: `PUT` da verba e POST do gasto em sequência, com tratamento de erro sem sucesso falso; teste com cliente fake cobre sucesso e falha do PUT.
- [x] 2.4 Rotular o saldo negativo da verba de sistema como gastos sem categoria; verificar visualmente no emulador.

## 3. Integração

- [x] 3.1 Rodar as verificações do README (backend e Android) e `graphify update .`; todas passam.

## Workflow follow-up

- Revisar o comportamento do fechamento do mês para a verba de sistema quando a change #88 entrar em `main`.
- Arquivar a change após revisão.
