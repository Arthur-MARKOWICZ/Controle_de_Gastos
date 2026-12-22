# Tasks

Regras de negócio em TDD: teste falhando, implementação mínima, refatoração.

## 1. Base

- [ ] 1.1 Escrever o ADR-0043 (assinaturas e ponto premium) em `docs/decisions/`; verificar que cobre o contrato novo e a implementação que libera todos
- [ ] 1.2 Criar `PremiumAccess` em `identity` e o erro 403 `PREMIUM_REQUIRED`; teste com implementação que nega, e `ApplicationModules.verify()` passando
- [ ] 1.3 Migration V34: tabela de descartes, `source_id`/`due_date` e índice único em `in_app_alert`, duas colunas de preferência (default false), recriar o CHECK de `alert_type` com os tipos novos; verificar com os testes de integração

## 2. Lista, sugestões e calendário (backend)

- [ ] 2.1 Testes e implementação de `GET /api/v1/subscriptions` (total, pausadas, reajuste, 401, participante, terceiro)
- [ ] 2.2 Testes unitários do detector com histórico sintético (todos os cenários, mais virada de mês e de ano) e implementação
- [ ] 2.3 Testes e implementação de listar, aceitar e ignorar sugestões (sem duplicar o mês, 403/404, idempotência, log sem descrição)
- [ ] 2.4 Testes e implementação do calendário (quatro situações, dia 31, gasto anual, autorização, mês inválido)
- [ ] 2.5 Incluir os descartes na exportação e na exclusão do titular e atualizar `docs/privacy/inventario-de-dados.md`; verificar no teste de direitos do titular

## 3. Alertas (backend)

- [ ] 3.1 Preferências `priceIncrease` e `billDue`, opcionais no PUT; teste de cliente antigo, exportação e padrão desligado
- [ ] 3.2 Evento e alerta de reajuste com opt-in; teste ligado, desligado, premium negado, sem valor no alerta
- [ ] 3.3 Job de vencimento e alerta `BILL_DUE`; teste de véspera, repetição, dispensa, pausada, excluída, participante
- [ ] 3.4 Push dos dois tipos com payload mínimo; verificar nos testes do `PushDispatcher`
- [ ] 3.5 Atualizar `docs/api/openapi.yaml` e regenerar tipos (web e MCP); verificar o teste de contrato

## 4. Web

- [ ] 4.1 Tela `/assinaturas` e item de navegação, com testes de lista, vazio, erro, premium, aceitar, ignorar e acessibilidade
- [ ] 4.2 Toggles novos em `NotificationSettings`, textos em `PersistentAlerts` e no service worker; testes passando
- [ ] 4.3 Conferir no navegador em 375 px e desktop, claro e escuro

## 5. Android (KMP)

- [ ] 5.1 Contrato, gateway e JSON de assinaturas; testes de serialização
- [ ] 5.2 Tela e rota a partir de Mais; testes de navegação e de UI dos cenários
- [ ] 5.3 Toggles e textos dos alertas novos; `MonthWorkspace` deixa de tratar tipo desconhecido como saldo negativo; testes passando

## 6. Desktop

- [ ] 6.1 API, tipos e comando Rust necessários; testes passando
- [ ] 6.2 Tela Assinaturas e navegação, com testes dos cenários
- [ ] 6.3 Toggles e textos dos alertas novos em `OverviewScreen`; testes passando

## 7. Verificação final

- [ ] 7.1 Rodar as verificações do `README.md` (backend, web, mobile, desktop) e registrar o que não pôde ser testado
