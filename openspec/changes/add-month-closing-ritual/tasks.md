# Tasks

## 1. Persistência e contrato de acknowledgement

- [x] 1.1 Criar migração Flyway `month_closing_ack` (PK `owner_id` + `month`, `seen_at`, FK cascade) e verificar que o migrate sobe em ambiente de teste
- [x] 1.2 Atualizar inventário de privacidade com a tabela de ack (sem valores monetários) e verificar que o documento lista retenção/exclusão com a conta
- [x] 1.3 Redigir ADR curto (ou adendo ao ADR-0007) registrando os endpoints públicos de fechamento sem alterar ADR-0022; verificar que o ADR cita monólito modular e ausência de cron/fila/cache

## 2. Domínio e API de fechamento (TDD)

- [x] 2.1 Testes falhando + implementação dos sinais `UNALLOCATED_INCOME`, `LIMIT_UNUSED` e `GOAL_UNDERFUNDED` no serviço de fechamento; verificar strings decimais com duas casas e cenários zero/positivo
- [x] 2.2 Testes falhando + implementação da lista de overruns (LIMIT/FIXED negativas; GOAL fora); verificar os cenários da spec `ledger/month-closing`
- [x] 2.3 Testes falhando + implementação de `pending` / `ack` idempotente; verificar que ack sem ações não cria `CONTRIBUTION` nem muda `baseAmount`
- [x] 2.4 Testes falhando + `POST .../actions` de aporte pontual (`CONTRIBUTION` no mês novo, só verbas que acumulam); verificar rejeição 400 para LIMIT e ack implícito no sucesso
- [x] 2.5 Testes falhando + ajuste opcional de `baseAmount` via actions com soma-base ≤ renda e `version`; verificar 400 quando a soma excede a renda
- [x] 2.6 Testes de autorização: titular ok; participante/terceiro sem payload do dono; verificar que mutações de terceiro falham
- [x] 2.7 Expor controller + OpenAPI (`GET` fechamento, `POST` ack, `POST` actions) com `Cache-Control: no-store` e Money como string; verificar contrato gerado/alinhado ao OpenAPI do projeto

## 3. UI web

- [x] 3.1 Cliente API web para month-closing (GET/ack/actions) e verificar testes de mapeamento do DTO
- [x] 3.2 Wizard guiado (resumo consumi/apliquei, estouros, decisão) com manter = ack; verificar cenários de `ui-web/month-closing`
- [x] 3.3 Marcadores visuais distintos (`--accent` / `--success` / `--danger`) com rótulos em português; verificar teste de presença dos três tons/rótulos
- [x] 3.4 Ação primária aporte pontual e secundária tornar permanente; copy de LIMIT_UNUSED sem afirmar carry; verificar testes de UI
- [x] 3.5 Gatilho na Visão geral quando `pending=true` e não reabrir após ack; participante sem ritual; verificar `ui-web/overview`

## 4. UI Android

- [x] 4.1 Gateway/contrato KMP para month-closing e verificar testes de parsing
- [x] 4.2 Fluxo guiado pós-auth na primeira abertura do mês novo com manter/aporte; verificar cenários de `ui-mobile/month-closing` (alvo Android)
- [x] 4.3 Marcadores e CTAs alinhados à web (rótulos + tons); verificar teste de UI JVM/Compose aplicável

## 5. Verificação integrada

- [x] 5.1 Rodar verificações documentadas no `README.md` relevantes a backend + web + mobile e confirmar que os testes novos passam
- [x] 5.2 Conferir que nenhum artefato introduziu cache, fila, cron global ou mudança de carry LIMIT/FIXED

## Workflow follow-up

- Após revisão humana, aplicar com `/openspec-apply-change` (este arquivo só planeja).
- Arquivar a change quando a implementação e o `/openspec-verify-change` estiverem ok.
- Branch sugerida: `feat/issue-88-fechamento-mes` a partir de `origin/main` (criar/trocar fora do apply se as regras de git do agente impedirem checkout).
