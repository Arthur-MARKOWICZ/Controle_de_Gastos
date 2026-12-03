# ADR-0036: Ritual de fechamento do mês

## Status

Aceito

## Data

2026-11-28

## Contexto

Na virada do mês o titular precisa de um momento único para revisar o mês
fechado (o que consumiu, o que aplicou, sobras e estouros) e decidir se mantém
o plano ou faz aportes pontuais / ajustes de base. Já existem o resumo de
histórico (ADR-0028), o saldo mensal sem carry para `LIMIT`/`FIXED`
(ADR-0022) e aporte/`changeBaseAmount` no ledger; faltava o contrato público
de orquestração e o acknowledgement idempotente.

A economia em `LIMIT` continua sendo só sinal visual: este ADR **não altera**
as regras de carry do ADR-0022.

## Decisão

1. **Capacidade no módulo `ledger` (monólito modular).** Sem módulo Modulith
   novo. Um serviço/controller de fechamento agrega leituras já existentes e
   reutiliza `CONTRIBUTION` e atualização de base. Sem microserviços.
2. **Sem cron, fila ou cache.** O ritual dispara sob demanda na primeira
   abertura do mês novo pelo cliente. Não há job no 1º dia útil, broker,
   Redis, Caffeine, Spring Cache nem qualquer outro mecanismo de cache.
3. **Persistência mínima de acknowledgement.** Tabela `month_closing_ack`
   (`owner_id`, `month` `YYYY-MM`, `seen_at`), PK composta, FK
   `user_account(id) ON DELETE CASCADE`, sem valores monetários
   (`V25__create_month_closing_ack.sql`).
4. **Endpoints públicos** (fuso `America/Sao_Paulo`; mês padrão = civil
   anterior a `hoje`; `Cache-Control: no-store`; dinheiro como string
   decimal com duas casas; erros em `application/problem+json`):

| Método | Caminho | Função |
|--------|---------|--------|
| `GET` | `/api/v1/month-closing?month=YYYY-MM` | Payload de fechamento + `pending` |
| `POST` | `/api/v1/month-closing/{month}/ack` | Só acknowledgement (“manter”) |
| `POST` | `/api/v1/month-closing/{month}/actions` | Aportes e/ou ajustes de base; ack implícito no sucesso |

5. **Autorização.** Só o titular da conta/verbas próprias opera o ritual.
   Participante ou terceiro não recebe payload do dono; mutações de terceiro
   falham.

## Alternativas consideradas

| Alternativa | Por que não |
|---|---|
| Módulo `reporting` novo | O ritual muta (aporte/plano); reporting permanece leitura/export |
| Cron no 1º dia útil | Carga concentrada e complexidade sem ganho; quem não abre o app não precisa do ritual |
| Fila / cache | Proibidos sem ADR próprio; o volume atual cabe no monólito |
| Alterar carry de LIMIT (ADR-0022) | Economia de limite não é saldo transferível; o sinal `LIMIT_UNUSED` não muda essa regra |

## Consequências

- Inventário de privacidade passa a listar `month_closing_ack`, com retenção
  até exclusão da conta (cascade).
- Clientes web e Android passam a consultar o GET após autenticação; desktop
  e MCP ficam fora deste corte.
- Rollback: clientes param de chamar; a tabela de ack é inofensiva (sem PII
  financeiro).

## Quando revisar

- Push mensal ou lembrete de fechamento (hoje fora de escopo).
- Incluir FIXED em sinal de “economia positiva” (hoje só LIMIT_UNUSED).

Relacionados: ADR-0001, ADR-0003, ADR-0007, ADR-0022, ADR-0028.
