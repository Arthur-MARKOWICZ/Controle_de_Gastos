# Proposal

## Why

Lançar gasto a gasto é o maior atrito do produto; importar extrato e fatura é o recurso que mais convence a pagar (issue #146, plano de monetização). Esta mudança cobre a etapa 1 (arquivo), sem custo por usuário nem operador externo.

## What Changes

- Importação de extrato bancário e fatura de cartão em OFX e CSV, com limite de tamanho e de linhas e validação estrita.
- Pré-visualização antes de confirmar: nada é gravado até a confirmação.
- Verba sugerida por linha a partir do histórico da própria pessoa (mesma descrição); sem correspondência, "Sem categoria".
- Detecção de duplicados: reimportar o mesmo arquivo não duplica lançamentos; possível duplicata de lançamento manual vem desmarcada.
- Só saídas viram `EXPENSE`. Créditos (salário, estorno, pagamento de fatura) aparecem como ignorados.
- O arquivo é processado em memória e não é guardado.
- Tela de importação na web.

Sobre "reaproveitar `ledger/expense-suggestions`" (texto da issue): a sugestão vigente ordena verbas por dia da semana e hora do lançamento, sem olhar a descrição, e não serve para linhas de extrato. A categorização por descrição é comportamento novo; `expense-suggestions` não muda.

### Fora do escopo

- Etapa 2 (Open Finance, Pluggy/Belvo): exige ADR próprio depois desta etapa.
- Telas de importação no Android, desktop e tool no MCP (a API já permite incluí-las depois).
- Importar em verba de outra pessoa (compartilhada comigo), importar receitas/rendas extras ou aportes.
- PDF, XLSX, OCR, mapeamento manual de colunas de CSV, regras de categorização editáveis, ML/LLM.
- Desfazer a importação em lote (cada gasto pode ser excluído como hoje).
- Cobrança/limite por plano (monetização).

## Capabilities

### New Capabilities

- `ledger/statement-import`: leitura de OFX/CSV, pré-visualização, sugestão de verba, deduplicação e confirmação.
- `ui-web/statement-import`: fluxo web de enviar arquivo, revisar e confirmar.

### Modified Capabilities

Nenhuma.

## Impact

- Backend, módulo `ledger`: dois endpoints novos, coluna de impressão digital em `ledger_entry` (migração Flyway).
- Web: tela nova; `docs/api/openapi.yaml` e tipos gerados atualizados.
- `docs/privacy/inventario-de-dados.md` atualizado.
- ADRs: novo ADR (contrato público, persistência e tratamento de dados — AGENTS.md). Restringem: ADR-0003 (privacidade), ADR-0006 (dinheiro decimal), ADR-0022 (saldo), ADR-0031 (recorrência continua com confirmação), ADR-0037 (OpenAPI), ADR-0041 (verbas compartilhadas; não afetado por restringir a verbas próprias).
- Sem dependência nova, cache, fila ou serviço externo.
