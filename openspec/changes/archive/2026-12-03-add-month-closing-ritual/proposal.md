# Proposal

## Why

O modelo de verbas acumuláveis (premissa 2) não tem um momento que mostre o que
aconteceu no mês e o que segue. Sem esse ritual, renda não alocada, economia em
`LIMIT` e metas abaixo do plano misturam-se na cabeça do titular — e a sobra
acaba “sumindo” sem decisão consciente (issue #88 / NEG-006).

## What Changes

- Fluxo guiado de **fechamento do mês anterior**, disparado na **primeira
  abertura autenticada do app no mês civil novo** (`America/Sao_Paulo`), na web
  e no Android — sem cron em massa nem dia fixo para todos.
- Passo de resumo reutilizando o contrato já existente de
  “consumi / apliquei” (`GET /history/summary` / ADR-0028), mais três sinais
  visualmente distintos:
  - renda não alocada do mês fechado (tom neutro/destaque, `--accent`);
  - economia em verbas `LIMIT` (positivo, `--success`) — permissão não usada,
    não saldo guardado (ADR-0022);
  - metas de aporte abaixo do planejado (negativo, `--danger`).
- Passo de estouros: verbas `LIMIT`/`FIXED` com saldo negativo no mês fechado.
- Passo de decisão sobre a sobra:
  - **Manter** = dispensar sem mutação;
  - **Aporte pontual** (`CONTRIBUTION`) na competência do mês novo (default de
    ação) para verbas que acumulam;
  - **Tornar permanente** = CTA secundário que altera `baseAmount` (plano),
    respeitando soma-base ≤ renda.
- Persistência leve de “fechamento M−1 já visto” por titular, para o gatilho
  não repetir no mesmo mês.
- Economia em `LIMIT` pode sugerir “transformar em aporte” (narrativa →
  `CONTRIBUTION` numa meta); **não** inventa carry de limite.

### Fora de escopo

- Push / alerta in-app mensal de fechamento (opcional na issue; canal do
  NEG-003/#85 existe, evento novo fica para change posterior).
- Canal desktop (Tauri) e MCP neste corte.
- Mudança da regra de carry de `LIMIT`/`FIXED` (ADR-0022 permanece).
- Rendas extras (NEG-007), PWA além do já entregue, importação OFX/CSV.
- Filas, cron global no 1º dia útil, microserviços ou qualquer cache.
- Transferência ledger-a-ledger entre verbas; o ritual não move saldo de
  `LIMIT` (não existe saldo residual).

## Capabilities

### New Capabilities

- `ledger/month-closing`: leitura do fechamento do mês anterior (resumo,
  sinais, estouros), registro de “já visto” e aplicação das ações do ritual
  (aporte pontual; opcionalmente encaminha alteração de plano via envelopes).
- `ui-web/month-closing`: wizard de fechamento na web na primeira abertura do
  mês novo.
- `ui-mobile/month-closing`: mesmo fluxo no Android (KMP).

### Modified Capabilities

- `ui-web/overview`: a Visão geral MUST disparar ou encaixar o ritual quando
  houver fechamento pendente do mês anterior para o titular.

## Impact

- **API**: novos endpoints autenticados sob `/api/v1/...` (provável prefixo
  `month-closing` ou equivalente no módulo `ledger`); reuso de
  `HistorySummary`, fórmulas de saldo mensal e `CONTRIBUTION` existentes;
  OpenAPI atualizado. Tabela pequena de acknowledgement (sem cache).
- **Clientes**: web (Next.js) e Android; desktop/MCP fora.
- **ADRs**:
  - **ADR-0022**: restringe — economia `LIMIT` é sinal, não carry; sem ADR novo
    se o ritual respeitar isso.
  - **ADR-0028 / V16**: “consumi / apliquei” já existe; o ritual só orquestra.
  - **ADR-0006 / ADR-0007**: dinheiro `BigDecimal` escala 2; aporte pontual é
    `CONTRIBUTION` já modelado.
  - **ADR-0001**: monólito modular; sem módulo novo obrigatório (cabe em
    `ledger` + UI). Contrato público novo pode merecer nota curta no design;
    ADR só se a aplicação revelar fronteira nova de módulo.
  - **ADR-0033**: push mensal fora deste change.
- **Testes**: TDD nas regras de sinais, acknowledgement, autorização
  (titular vs participante vs terceiro) e ações de aporte/plano.
- **Issue**: [GitHub #88](https://github.com/Arthur-MARKOWICZ/Controle_de_Gastos/issues/88);
  branch sugerida: `feat/issue-88-fechamento-mes` a partir de `origin/main`.
