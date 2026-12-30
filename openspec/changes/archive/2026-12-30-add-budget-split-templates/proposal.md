# Proposal

## Why

Hoje a pessoa informa a renda e precisa definir sozinha o valor de cada verba. Quem nunca montou um orçamento não tem um ponto de partida nem como saber se a divisão cabe na própria realidade. A issue #196 pede modelos de divisão em percentuais, ajustáveis, que viram verbas depois de revisados.

## What Changes

- Fluxo opcional "Dividir minha renda" na web e no Android, aberto pela tela de Verbas e oferecido depois de salvar a renda a quem ainda não tem verbas.
- Três pontos de partida: **60/20/10/10**, **50/30/20** e **Montar do zero**. Em todos, a pessoa edita nome, tipo e percentual de cada parte.
- Prévia em reais de cada parte, total alocado, restante não alocado e bloqueio acima de 100%.
- Os percentuais incidem sobre a **renda ainda disponível** no mês corrente (renda menos o que já está comprometido). Sem verbas, é a renda inteira.
- Revisão antes de confirmar: nome, tipo e valor de cada verba, com a opção de quebrar uma parte em várias (ex.: aluguel, luz, internet).
- Confirmação única e atômica: cria todas as verbas ou nenhuma, sem tocar nas existentes.
- A divisão confirmada fica salva por pessoa e reabre o fluxo preenchido da próxima vez.
- Texto visível de que os modelos são pontos de partida educativos, não recomendação financeira.

### Fora de escopo

- Recomendar produtos de investimento ou movimentar dinheiro.
- Onboarding guiado (item 2.2 de `docs/product/product-roadmap.md`).
- Perguntas rápidas para sugerir modelo, comparação planejado x gasto real, recálculo quando a renda mudar e divisão de rendas extras.
- Vínculo entre a verba criada e a divisão salva.
- Criar gasto anual, meta de acumulação ou viagem pelo fluxo.
- Desktop, MCP e validação em iOS.

## Capabilities

### New Capabilities

- `envelopes/budget-split`: valor disponível para dividir, confirmação atômica da divisão em verbas, divisão salva e autorização.
- `ui-web/budget-split`: fluxo de modelos, edição, revisão e entradas na web.
- `ui-mobile/budget-split`: o mesmo fluxo no Android.

### Modified Capabilities

- `privacy/data-export`: a cópia inclui a divisão salva.
- `privacy/account-erasure`: a exclusão da conta apaga a divisão salva.

## Impact

- **ADRs:** novo ADR-0057 (divisão de renda salva e criação de verbas em lote). Respeita ADR-0006 (dinheiro), ADR-0028 (alocação de patrimônio), ADR-0037 (OpenAPI), ADR-0038 (renda extra fora da renda mensal) e ADR-0049 (verbas de negócio separadas).
- **Banco:** migration `V56` com as tabelas da divisão salva.
- **Backend:** módulos `envelopes` e `privacy`. Contrato novo em `/api/v1/envelopes/budget-split`.
- **Clientes:** web e Android; tipos regenerados a partir do OpenAPI.
- **Privacidade:** `docs/privacy/inventario-de-dados.md` passa a citar a divisão salva.
- **Issue:** GitHub #196.
