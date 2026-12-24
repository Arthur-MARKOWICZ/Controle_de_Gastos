# Tasks

## 1. Cópia e exclusão dos dados: backend

- [x] 1.1 Teste falhando e depois incluir rendas extras, acertos e fechamentos vistos em `TitularRightsService` (proprietário, participante, terceiro, 401); verificar com os testes de `privacy`
- [x] 1.2 Atualizar `docs/privacy/inventario-de-dados.md` (exportação, voz, widget) e o contrato OpenAPI se mudar; verificar pelo teste de contrato

- [x] 1.3 Teste falhando e depois apagar `income_entry`, `month_closing_ack` e `in_app_alert` em `eraseFinancialData` (titular, terceiro, acerto preservado, senha incorreta); verificar com os testes de integração de `privacy`

## 2. Cópia dos dados: clientes

- [x] 2.1 Web: botão com aviso, download JSON datado e erro; verificar com teste do componente
- [x] 2.2 Android: ação em "Mais" com aviso, gravação em `cacheDir/relatorios`, compartilhamento e limpeza no logout; verificar com testes de `shared`/`androidApp`

## 3. Lançamento por voz

- [x] 3.1 Testes falhando em `commonTest` com as frases da spec (valor, verba, data) e depois `parseSpokenExpense`; verificar com os testes de `shared`
- [x] 3.2 `EntrySheet` aceita data e descrição iniciais e mês da data; botão "Gasto por voz"; verificar com teste de UI em `jvmTest`
- [ ] 3.3 Android: `RecognizerIntent`, aviso na primeira vez, indisponibilidade e nenhuma persistência ou log da fala; verificar no emulador

## 4. Atalhos e widget de saldo

- [x] 4.1 Teste falhando e depois atalhos "Novo gasto" e "Gasto por voz" via `QuickExpenseIntents`; verificar com `QuickExpenseIntentsTest` e no emulador
- [x] 4.2 Teste falhando para o estado do widget (até 4 `LIMIT`, sem sessão, falha) e depois o widget Glance de saldo, só tela inicial; verificar com testes de `androidApp`
- [x] 4.3 Atualizar os dois widgets após lançamento, logout e exclusão da conta; verificar no emulador

## 5. Documentação e verificação

- [x] 5.1 Escrever `docs/decisions/0050-voz-copia-de-dados-e-widget-de-saldo.md` (inclui histórico sem limite no plano grátis); verificar links
- [ ] 5.2 Rodar as verificações do README.md e o aceite em emulador Android (voz, atalhos, widgets, cópia)
