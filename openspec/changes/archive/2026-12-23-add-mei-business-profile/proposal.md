# Proposta

## Why

MEIs e autônomos misturam dinheiro pessoal e do negócio na mesma conta e, no caso do
MEI, correm o risco de estourar o limite anual de faturamento ou perder o DAS sem
perceber. A issue #151 (plano de monetização) pede essa separação para um nicho que
paga mais e tem menos concorrência.

## What Changes

- Perfil de negócio opcional na conta: `MEI` (com data de abertura) ou `AUTONOMOUS`.
- Verbas ganham o contexto `PERSONAL` (padrão) ou `BUSINESS`; os gastos herdam o da verba.
- A pessoa escolhe o orçamento do negócio **separado** (padrão: verbas PJ fora da renda,
  dos totais e da projeção pessoais) ou **junto** (contam como hoje).
- Receitas do negócio como registro próprio, sem alterar a renda pessoal.
- Para MEI: faturamento do ano contra o limite (LC 123/2006 e LC 238/2026), proporcional
  no ano de abertura, com alertas opt-in em 80% e 100%.
- Para MEI: lembrete mensal opt-in do DAS e marcação de "pago" por competência.
- Aviso na web e no Android de que o app não substitui um contador, e fonte e data do limite.
- Ponto premium: os endpoints novos passam por `PremiumAccess` (hoje libera todos).

## Capabilities

### New Capabilities

- `business/business-profile`: perfil de negócio, escolha separado/junto e autorização.
- `business/business-revenue`: receitas do negócio, limite anual do MEI e alertas.
- `business/das-reminder`: lembrete do DAS e registro de pagamento.
- `envelopes/business-context`: contexto PF/PJ da verba e efeito nos totais pessoais.
- `ui-web/business-profile`: telas web.
- `ui-mobile/business-profile`: telas Android.

### Modified Capabilities

- `ledger/balance-projection`: a sobra e o guardado ignoram verbas do negócio no modo separado.
- `ledger/month-closing`: o fechamento pessoal ignora verbas do negócio no modo separado.
- `notifications/notification-preferences`: dois tipos novos, `MEI_LIMIT` e `DAS_DUE`.

## Fora do escopo

- MEI transportador autônomo de cargas (limite e DAS próprios).
- Cálculo do valor ou emissão da guia do DAS, DASN-SIMEI, nota fiscal e cálculo de impostos.
- Consequências do excesso de limite (desenquadramento); o app só avisa e indica um contador.
- Importar receitas por OFX/CSV; relatórios PJ; filtro PF/PJ em relatórios e linha do tempo.
- Mais de um negócio ou CNPJ por conta; teto de verbas pela receita do negócio.
- Telas no desktop e ferramentas MCP (só os tipos gerados mudam).
- Cobrança e planos; iOS não é testado.

## Impact

- **ADR novo (0048):** módulo `business`, contrato público novo e dado financeiro novo.
  Restrições: ADR-0001, 0003, 0006, 0022, 0023 (exclusão), 0033, 0037, 0038, 0043.
  Atualiza `docs/privacy/` (inventário). Sem cache, fila ou microserviço.
- **Backend:** módulo `business`; `envelopes` (contexto e teto), `ledger` (projeção e
  fechamento), `notifications`, `privacy` (exportação); uma migração Flyway.
- **Clientes:** web, Android, `docs/api/openapi.yaml` e tipos gerados.
