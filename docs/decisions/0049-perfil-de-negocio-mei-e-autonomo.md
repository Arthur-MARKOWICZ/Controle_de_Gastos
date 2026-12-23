# ADR-0049: Perfil de negócio para MEI e autônomo

## Status

Aceito. Complementa o [ADR-0043](0043-assinaturas-contas-a-pagar-e-ponto-premium.md)
(alertas e ponto premium) e o [ADR-0033](0033-notificacoes-web-push-e-lembrete-local.md).

## Data

2026-12-23

## Contexto

A issue #151 pede separar o dinheiro pessoal do dinheiro do negócio e, para o MEI,
acompanhar o limite anual de faturamento e o DAS.

## Decisão

- **Módulo `business`** (perfil, receitas, limite, DAS). Não depende de `envelopes`,
  `ledger` nem `income`; a porta `BusinessEnvelopes` é implementada por `envelopes`.
- **Contexto é a coluna `envelope.context`** (`PERSONAL`, padrão, ou `BUSINESS`); os
  lançamentos herdam o da verba.
- **Orçamento separado (padrão) ou junto**, do perfil, segue o dono da verba: no separado,
  a verba do negócio fica fora do teto de renda, dos totais (também para participantes),
  da projeção e do fechamento. Toda leitura de verba traz `countsInPersonalBudget`, derivado
  do modo do dono, para os clientes não decidirem pelo perfil de quem olha.
- **Desativar** mantém a linha do perfil (`active = false`): receitas e DAS voltam na
  reativação e o histórico segue separado.
- **Receitas** são registro próprio, com remoção lógica; não viram renda. Data futura é
  aceita, como na renda extra (ADR-0038).
- **Limites** ficam em `MeiLimits`, no código, com lei e data de conferência devolvidas
  pela API. Mudança de lei é uma linha nova e um deploy.
- **Alertas** `MEI_LIMIT` (80% e 100%) e `DAS_DUE` (dia 15 ao 20), por evento sem valores,
  só com opt-in. Unicidade em `in_app_alert`: `(owner_id, due_date, threshold)` para o
  limite (`due_date` = 1º de janeiro do ano) e `(owner_id, due_date)` para o DAS
  (`due_date` = vencimento). Esses alertas não têm verba.
- **Contrato.** `GET/PUT/DELETE /api/v1/business/profile`, `GET/POST .../revenues`,
  `DELETE .../revenues/{id}`, `GET .../revenues/summary?year=`, `GET .../das`,
  `PUT/DELETE .../das/{AAAA-MM}`; `context` opcional em verbas; `meiLimit` e `dasDue`
  opcionais nas preferências; `envelopeId` e `envelopeName` de alerta passam a aceitar nulo.
- **Premium:** os endpoints passam por `PremiumAccess` (hoje libera todos).
- Migração V48, aditiva. Sem cache, fila ou microserviço.

## Fontes legais (conferidas em 2026-12-23)

| Regra | Valor | Fonte |
|---|---|---|
| Limite até 2026 | R$ 81.000,00; abertura: R$ 6.750,00 × meses | [LC 123/2006, art. 18-A, §§ 1º e 2º (redação da LC 155/2016)](https://www.planalto.gov.br/ccivil_03/leis/lcp/lcp123.htm) |
| Limite de 2027 | R$ 110.000,00; abertura: R$ 9.166,67 × meses | [LC 238/2026, art. 2º](https://portaldalegislacao.presidencia.gov.br/ccivil_03/leis/lcp/lcp238.htm) |
| Limite a partir de 2028 | R$ 140.000,00; abertura: R$ 11.666,67 × meses | [LC 238/2026, arts. 1º e 10](https://portaldalegislacao.presidencia.gov.br/ccivil_03/leis/lcp/lcp238.htm) |
| Vencimento do DAS | dia 20 do mês seguinte à competência | [INSS: contribuição de janeiro vence dia 20 de fevereiro](https://www.gov.br/inss/pt-br/noticias/mei-contribuicao-de-janeiro-vence-nesta-terca-feira-confira-o-valor); [MEMP: prazos de janeiro](https://www.gov.br/memp/pt-br/assuntos/noticias/meis-e-pequenos-negocios-devem-ficar-atentos-aos-prazos-de-janeiro) |

Sem expediente bancário o vencimento passa ao dia útil seguinte; o app diz isso no texto
e usa o dia 20 no lembrete. Não cobre o MEI transportador de cargas.

## Consequências

- APK antigo mostra texto genérico nos avisos novos (são opt-in), sem nome de verba;
  atualizar o app antes de ligar os avisos.
- Rollback: apagar os alertas dos tipos novos antes de voltar o código.
