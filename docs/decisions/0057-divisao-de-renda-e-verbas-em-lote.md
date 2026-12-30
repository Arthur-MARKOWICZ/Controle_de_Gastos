# ADR-0057: Divisão de renda salva e criação de verbas em lote

- Status: aceito
- Data: 2026-12-30
- Change: `openspec/changes/add-budget-split-templates`
- Issue: #196

## Contexto

Quem informa a renda ainda precisa definir sozinho o valor de cada verba. A issue #196 pede modelos em
percentuais, ajustáveis, que viram verbas depois de revisados. `POST /api/v1/envelopes` cria uma verba por vez;
montar o lote no cliente deixaria a criação pela metade em caso de falha.

## Decisão

1. **Contrato no módulo `envelopes`:** `GET` e `POST /api/v1/envelopes/budget-split`, documentado no OpenAPI
   (ADR-0037). O `GET` devolve renda, disponível e a divisão salva; o `POST` cria as verbas e salva a divisão.
2. **Modelos são constantes dos clientes** (web e Android). A API só guarda `SIXTY_TWENTY`,
   `FIFTY_THIRTY_TWENTY` ou `CUSTOM` para reabrir a tela.
3. **Percentual inteiro, de 1 a 100, sobre o disponível:** renda menos a alocação comprometida no mês, sem renda
   extra (ADR-0038) e sem verbas de negócio separadas (ADR-0049). O cliente calcula a prévia em centavos,
   arredondando para baixo; o servidor não recalcula por percentual e garante soma dos percentuais ≤ 100 e soma
   das verbas ≤ disponível. Dinheiro segue o ADR-0006.
4. **Confirmação atômica:** numa transação, o upsert de `budget_split` trava a linha da pessoa, o disponível é
   recalculado e comparado com `expectedAvailable` (`409 BUDGET_SPLIT_STALE`), e as verbas são criadas pelo mesmo
   caminho da criação avulsa. Qualquer falha desfaz tudo.
5. **Persistência:** uma divisão por pessoa (`budget_split` e `budget_split_part`, migration `V56`), sem vínculo
   com as verbas criadas. Entra na exportação e é apagada na exclusão da conta.
6. **Tipos das partes:** `FIXED`, `LIMIT` ou `GOAL`. Reserva e investimento usam `GOAL`, que consome renda todo
   mês; investimento pode ser marcado como alocação de patrimônio (ADR-0028).

## Alternativas descartadas

- Módulo `budgeting`: só repassaria chamadas para `envelopes`.
- Endpoint ou tabela de modelos: são três e fixos.
- Chave de idempotência: exigiria armazenamento extra; a trava com `expectedAvailable` já evita repetir o lote.
- `SAVINGS_TARGET` para reserva: não reserva renda e exige valor-alvo.

## Consequências

- A regra de arredondamento existe em dois clientes e é testada nos dois.
- A trava não cobre uma criação avulsa de verba no mesmo instante, limitação que a criação avulsa já tem.
- Reabrir a divisão com outras verbas criadas produz outros valores; a tela mostra o disponível atual.
- Desktop, MCP e iOS ficam fora.
