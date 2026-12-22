# Tasks

Regras de negócio em TDD: teste falhando, implementação mínima, refatoração.

## 1. Base

- [x] 1.1 Escrever o ADR-0043 (assinaturas e ponto premium) em `docs/decisions/`; verificar que cobre o contrato novo e a implementação que libera todos
- [x] 1.2 Criar `PremiumAccess` em `identity` e o erro 403 `PREMIUM_REQUIRED`; teste com implementação que nega, e `ApplicationModules.verify()` passando
- [x] 1.3 Migration V34: tabela de descartes, `source_id`/`due_date` e índice único em `in_app_alert`, duas colunas de preferência (default false), recriar o CHECK de `alert_type` com os tipos novos; verificar com os testes de integração

## 2. Lista, sugestões e calendário (backend)

- [x] 2.1 Testes e implementação de `GET /api/v1/subscriptions` (total, pausadas, reajuste, 401, participante, terceiro)
- [x] 2.2 Testes unitários do detector com histórico sintético (todos os cenários, mais virada de mês e de ano) e implementação
- [x] 2.3 Testes e implementação de listar, aceitar e ignorar sugestões (sem duplicar o mês, 403/404, idempotência, log sem descrição)
- [x] 2.4 Testes e implementação do calendário (quatro situações, dia 31, gasto anual, autorização, mês inválido)
- [x] 2.5 Incluir os descartes na exportação e na exclusão do titular e atualizar `docs/privacy/inventario-de-dados.md`; verificar no teste de direitos do titular

## 3. Alertas (backend)

- [x] 3.1 Preferências `priceIncrease` e `billDue`, opcionais no PUT; teste de cliente antigo, exportação e padrão desligado
- [x] 3.2 Evento e alerta de reajuste com opt-in; teste ligado, desligado, premium negado, sem valor no alerta
- [x] 3.3 Job de vencimento e alerta `BILL_DUE`; teste de véspera, repetição, dispensa, pausada, excluída, participante
- [x] 3.4 Push dos dois tipos com payload mínimo; verificar nos testes do `PushDispatcher`
- [x] 3.5 Atualizar `docs/api/openapi.yaml` e regenerar tipos (web e MCP); verificar o teste de contrato

## 4. Web

- [x] 4.1 Tela `/assinaturas` e item de navegação, com testes de lista, vazio, erro, premium, aceitar, ignorar e acessibilidade
- [x] 4.2 Toggles novos em `NotificationSettings`, textos em `PersistentAlerts` e no service worker; testes passando
- [x] 4.3 Conferir no navegador em 375 px e desktop, claro e escuro

## 5. Android (KMP)

- [x] 5.1 Contrato, gateway e JSON de assinaturas; testes de serialização
- [x] 5.2 Tela e rota a partir de Mais; testes de navegação e de UI dos cenários
- [x] 5.3 Toggles e textos dos alertas novos; `MonthWorkspace` deixa de tratar tipo desconhecido como saldo negativo; testes passando

## 6. Desktop

- [x] 6.1 API, tipos e comando Rust necessários; testes passando
- [x] 6.2 Tela Assinaturas e navegação, com testes dos cenários
- [x] 6.3 Toggles e textos dos alertas novos em `OverviewScreen`; testes passando

## 7. Verificação final

- [x] 7.1 Rodar as verificações do `README.md` (backend, web, mobile, desktop) e registrar o que não pôde ser testado
  - Não testado: iOS; app Android e desktop em execução real (só testes e build); push real em dispositivo; no navegador, a API foi simulada e o diálogo de aceite não foi conferido
  - Em 375 px todas as telas web já estouram a largura por causa do cabeçalho do `AppShell` (553 px), anterior a esta change
