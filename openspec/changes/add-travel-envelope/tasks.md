# Tasks

## 1. Decisão e documentos

- [x] 1.1 Escrever `docs/decisions/0056-moeda-por-verba-e-verba-de-viagem.md` (moeda na verba, lista fechada, sem conversão, isolamento dos totais, divisão igualitária); verificar que cita ADR-0006, 0007, 0022, 0037 e 0041 e as alternativas do design
- [x] 1.2 Atualizar `docs/ideas/fundacao-tecnica.md` e a regra monetária de `AGENTS.md` para admitir moeda estrangeira só em viagem; verificar que nenhum dos dois contradiz o ADR-0056

## 2. Domínio e persistência da viagem (TDD)

- [x] 2.1 Testes falhando e depois `EnvelopeCurrency` e `TRAVEL` em `Envelope`: criação, planejado opcional e sem teto, datas, moeda, propósito imutável, recusa de alocação de patrimônio e de divisão proporcional; verificar com `./gradlew unitTest`
- [x] 2.2 Migration `V54` com colunas e CHECKs do design; verificar com teste de integração que verbas existentes ficam em `BRL` e que o banco recusa planejado, datas ou moeda estrangeira fora de `TRAVEL`
- [x] 2.3 Criar, editar e ler viagem em `/api/v1/envelopes`, com `currency` e `travel`, sem validação de renda; verificar com integração cobrindo proprietário, `MEMBER`, `DEPENDENT`, terceiro e sem sessão, e que o não alocado não muda
- [x] 2.4 Atualizar `docs/privacy/inventario-de-dados.md` com os campos novos; verificar que a linha de `envelope` lista todas as colunas de `V54`

## 3. Lançamentos e total (TDD)

- [x] 3.1 Total gasto, restante e excedido, sem recorte de mês, em `/envelopes` e `/ledger/summary`; verificar com viagem que cruza meses, passagem anterior à criação, gasto excluído e pendente
- [x] 3.2 Recusar aporte, recorrência e moeda divergente ao registrar, editar e mover gasto; verificar os códigos `CURRENCY_MISMATCH` e que nada é gravado
- [x] 3.3 Trava de moeda com porta de existência de lançamentos e bloqueio de linha; verificar `CURRENCY_LOCKED` com gasto ativo, excluído e pendente, e um teste concorrente de troca e primeiro gasto
- [x] 3.4 Devolver a moeda da verba em lançamentos, revisões e eventos da linha do tempo, inclusive o `summary` de edição; verificar com viagem em EUR em cada endpoint

## 4. Isolamento dos totais (TDD)

- [x] 4.1 `Envelope.countsInBrlTotals()` aplicado a `sumHistory`, `historySummary` e linha do tempo, com `foreignTotals` e `foreignExpenses`; verificar com período em BRL, EUR e USD e que viagens não entram em `accumulatedBalance`
- [x] 4.2 Fechamento do mês sem sinais nem estouro de viagem e sem moeda estrangeira no resumo; verificar em `MonthClosingServiceTest`
- [x] 4.3 Relatório de gastos por tipo só em BRL e tabela de outras moedas no relatório por período; verificar conteúdo de XLSX e PDF e a omissão para dependente
- [x] 4.4 Excluir viagem em outra moeda das sugestões de gasto e da importação de extrato, e toda viagem da detecção de assinaturas; verificar com os cenários de cada spec
- [x] 4.5 Confirmar por teste que a projeção de saldo ignora viagens

## 5. Compartilhamento (TDD)

- [x] 5.1 Recusar `INCOME_PROPORTIONAL` em viagem e devolver a moeda nas pendências; verificar aprovação por limite em EUR e que a renda não é lida
- [x] 5.2 Acerto da viagem inteira sem `from`/`to`, na consulta e no registro de recebimento, com `currency`; verificar o exemplo de três pessoas, recebimento quitando a dívida, uma só data (`400`) e que verbas comuns não mudaram

## 6. Alertas e privacidade (TDD)

- [x] 6.1 Alerta `NEGATIVE_BALANCE` de viagem com referência fixa no mês de criação, resolvido também por mudança do planejado; verificar cruzamento em meses diferentes e viagem sem planejado
- [x] 6.2 Incluir moeda, planejado e datas na exportação do titular; verificar em `TitularRightsApiIntegrationTest`, inclusive terceiro

## 7. Contrato

- [x] 7.1 Regenerar o OpenAPI e os tipos dos clientes, com `currency` como enum; verificar com `ApiContractIntegrationTest` e a compilação de web, desktop e MCP

## 8. Web

- [x] 8.1 Formatação e entrada de valor pela moeda recebida, substituindo BRL fixo onde o valor vem de uma verba; verificar com testes de `money.ts` para BRL e EUR
- [x] 8.2 Formulário de viagem e seção "Viagens" em `/verbas`, com card e edição, e termo "Viagem" no glossário; verificar com testes de componente (sem planejado, excedido, moeda travada, participante) e `accessibility.test.tsx`
- [x] 8.3 Lançamento de gasto, histórico e linha do tempo com moeda e subtotais; verificar com testes de `ExpenseForm`, `QuickExpenseDialog` e `HistoryPage`
- [x] 8.4 Regras, acerto da viagem inteira, pendências e aviso ao arquivar; verificar com testes de `SettlementPanel`, `SharingRulesPanel` e `ApprovalsPanel`

## 9. Android

- [x] 9.1 Moeda no contrato, no gateway e na formatação de `Money`, sem ponto flutuante; verificar com testes em `commonTest` e `AndroidApiGatewayTest`
- [x] 9.2 Formulário e card de viagem na lista de verbas; verificar com testes de UI do `shared` (sem planejado, excedido, moeda travada, participante, 360 dp)
- [x] 9.3 Folha de lançamento, histórico e linha do tempo com moeda e subtotais, e widgets sem viagens em outra moeda; verificar troca de verba na folha e envio em EUR
- [x] 9.4 Regras, acerto da viagem inteira, pendências e aviso ao encerrar; verificar com testes de `SharedEnvelopeManagementTest`

## 10. Desktop e MCP

- [x] 10.1 Desktop exibe viagens e registra gasto na moeda delas, sem criar viagem; verificar com vitest de `EnvelopesScreen` e `ExpenseDialog`
- [x] 10.2 MCP informa moeda e subtotais, confirma e registra gasto na moeda da verba e recusa criar viagem; verificar em `server.test.ts`

## 11. Integração

- [x] 11.1 Jornada E2E na web: criar viagem em EUR, convidar, lançar acima do planejado e conferir acerto e histórico; verificar com `make e2e`
- [x] 11.2 Rodar `make check` e, no emulador Android, criar viagem, lançar em EUR e conferir o acerto; registrar que iOS não foi validado
  - `make check` completo: backend `./gradlew check` (2007 testes, JaCoCo linha 96,45% / ramo 85,71%); web lint + `test:coverage` (911 testes, linhas 84,33% / ramos 80,67%) + `pnpm build`; MCP `check:api` + `test:coverage` (171 testes) + typecheck/build; `mobile-check` (`:shared:jvmTest` 480 testes, `:androidApp:testDebugUnitTest` 140 testes, Kover, `assembleDebug`); desktop vitest (212 testes) + `cargo test` (34+25) + build do webview; `deploy-check`.
  - A invocação única `make check` parou em `web-check` porque o Vitest paralelo com cobertura estourou o limite padrão de 5 s neste ambiente; a mesma suíte passou com `--maxWorkers=1`. Os demais alvos do Makefile foram executados e passaram.
  - Emulador Android: não validado manualmente — este ambiente não tem `/dev/kvm` nem AVD. iOS: não validado (sem macOS/Xcode).
