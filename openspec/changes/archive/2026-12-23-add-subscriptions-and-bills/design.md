# Design

## Context

`recurring_entry` e `recurring_occurrence` (ADR-0031) já resolvem cadastro, pendência e confirmação, só para o proprietário. `notifications` consome eventos do `ledger` via Spring Modulith e grava `in_app_alert` sem valores (ADR-0033). Não há plano premium nem cobrança. Os três clientes tratam `type` de alerta desconhecido como saldo negativo (`PersistentAlerts.tsx`, `OverviewScreen.tsx`, `MonthWorkspace.kt`).

## Goals / Non-Goals

**Goals:** reaproveitar a recorrência como assinatura; não criar infraestrutura; deixar o bloqueio premium a um ponto de distância.

**Non-Goals:** ver "Fora do escopo" em proposal.md.

## Decisions

1. **Assinatura = recorrência `EXPENSE`.** Sem entidade nem marcador (decisão do usuário). Aluguel e luz aparecem junto.
2. **Endpoints no `ledger`:** `GET /api/v1/subscriptions`, `GET .../suggestions`, `POST .../suggestions/accept`, `POST .../suggestions/dismiss`, `GET .../calendar?month=AAAA-MM`. Descrição vai no corpo, nunca na URL. Editar e pausar usam os endpoints de recorrência existentes.
3. **Sugestões calculadas na consulta**, em memória sobre 6 meses de gastos (mesma abordagem de `ExpenseSuggestionService`). Alternativa (job + tabela de sugestões) exigiria sincronização sem ganho neste volume. Só o descarte é gravado: `subscription_suggestion_dismissal(envelope_id, description_key, created_at)`, chave primária nas duas primeiras, `ON DELETE CASCADE` com a verba.
4. **Aceite em endpoint próprio**, porque só o servidor sabe o mês do último gasto e precisa fixar `first_competence` depois dele. Criar pelo endpoint comum duplicaria o mês quando o dia sugerido é hoje.
5. **Reajuste detectado na confirmação.** `RecurringOccurrenceService.confirm` compara com o lançamento da confirmação anterior e publica `RecurringPriceIncreased`; a lista deriva o mesmo dado das ocorrências confirmadas, sem coluna nova. A recorrência não muda de valor sozinha.
6. **Vencimento:** job diário no `ledger` (09:00 America/Sao_Paulo, e no arranque se já passou das 09:00, como o gerador atual) publica `BillDue` para cada conta de amanhã; `notifications` filtra preferência e grava. Idempotência: colunas `source_id` e `due_date` em `in_app_alert`, índice único parcial para `BILL_DUE`.
7. **Alertas novos só existem com opt-in** (diferente dos atuais, criados sempre). Evita ruído mensal e impede que app desatualizado, que não consegue ligar o tipo, os mostre como saldo negativo. Quem liga na web e usa um APK antigo ainda vê o texto errado: aceito, atualizar o app resolve.
8. **Premium:** interface `PremiumAccess` em `identity` com uma implementação que sempre libera; chamada pelos serviços de assinaturas/calendário e pelos publicadores de alerta. Sem coluna, flag ou tela de plano: a issue de monetização troca a implementação. ADR-0043 registra isso e o contrato novo.
9. **Canais:** API, web, Android, desktop. MCP não ganha ferramentas; só regenera tipos.

## Risks / Trade-offs

- [Falso positivo ou negativo na detecção] → critérios estritos, descarte permanente; limites em constantes.
- [Descrição muda de um mês para outro e não é detectada] → aceito; cadastro manual continua.
- [Reajuste só percebido se a pessoa confirmar com o valor novo] → aceito; lançamento manual fora da pendência não conta.
- [Valor exibido no calendário de gasto anual é o valor anual, sem situação de pagamento] → sempre `SCHEDULED`.
- [`in_app_alert` restringe `alert_type` por CHECK (V32)] → a migration recria a restrição com os dois tipos novos.

## Migration Plan

Uma migration aditiva. A branch de #144 (não integrada) já usa V33 e ADR-0042: usar **V34** e **ADR-0043** e renumerar no merge se a ordem mudar (Flyway não aplica versão menor depois de maior). Rollback: reverter o código; colunas e tabela novas são ignoradas, mas alertas dos tipos novos precisam ser apagados antes, pois o enum antigo não os lê.
