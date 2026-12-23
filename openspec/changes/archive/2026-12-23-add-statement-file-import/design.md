# Design

## Context

`LedgerService.register` já concentra data, autorização, saldo e eventos. A verba "Sem categoria" é criada sob demanda (`EnvelopeService.getOrCreateUncategorized`). O nginx limita o corpo a `1m`. Não há upload na API. Ver proposal.md.

## Goals / Non-Goals

**Goals:** importar sem estado intermediário no servidor, idempotente, sem dependência nova.

**Non-Goals:** ver "Fora do escopo" na proposta.

## Decisions

1. **Tudo no módulo `ledger`** (`StatementImportService` + controller). Módulo novo exigiria justificativa sem ganho.
2. **Duas chamadas sem sessão de importação:** `POST /api/v1/imports/preview` (multipart: `file`, `source`) e `POST /api/v1/imports` (JSON: linhas `{fingerprint, occurredAt, amount, description, envelopeId}`). Alternativa: guardar o arquivo ou rascunho no banco — rejeitada (retenção de dado financeiro e limpeza). O cliente poderia forjar a impressão digital, mas só afetaria a deduplicação dos próprios dados.
3. **Parser próprio e pequeno.** OFX: extrair blocos `STMTTRN` (`FITID`, `DTPOSTED`, `TRNAMT`, `MEMO`/`NAME`) e `ACCTID`, o que cobre SGML e XML sem parser de XML (sem risco de XXE). CSV: separador `;` ou `,` detectado no cabeçalho, aspas respeitadas, colunas por nome (`data|date`, `descrição|title|histórico|lançamento`, `valor|amount`), datas `dd/MM/yyyy` ou `yyyy-MM-dd`, valores `1.234,56` ou `1234.56`. UTF-8 estrito com fallback Windows-1252. Biblioteca OFX/CSV — rejeitada para este subconjunto.
4. **Impressão digital:** SHA-256 de `ACCTID|FITID` (OFX) ou `data|valor|descrição sem diferença de maiúsculas, acentos e espaços (os números contam)|n` (CSV), `n` = ordem entre linhas iguais do arquivo. Sem `FITID`, o OFX usa a regra do CSV. Coluna `ledger_entry.import_fingerprint` anulável com índice único parcial `(author_id, import_fingerprint)`; inclui excluídos logicamente. A chave é o autor (quem importa); como a edição só move o gasto entre verbas do mesmo proprietário, autor e dono coincidem nos importados. A colisão concorrente aborta a transação e vira `409`.
5. **Confirmação reaproveita `LedgerService`:** método novo `registerImported` que grava a impressão digital e segue o `persist` atual (saldo, alertas). Uma transação para o lote. Linhas já importadas são puladas e contadas. Verba exige `ownerId == usuário` e não arquivada; como é o dono, o gate de aprovação (ADR-0041) e o aviso de gasto compartilhado não disparam.
6. **Sugestão em memória:** uma consulta dos gastos ativos do autor nos últimos 365 dias, agrupada pela descrição normalizada (sem números; só para a sugestão). Sem cache, sem ML.
7. **Upload em memória:** `spring.servlet.multipart.max-file-size=512KB`, `max-request-size=600KB` e `file-size-threshold=600KB`, para nada ir a arquivo temporário; cabe no `client_max_body_size 1m`.
8. **ADR novo** registra contrato, coluna e não retenção do arquivo.

## Risks / Trade-offs

- [CSV varia por banco] → cabeçalhos conhecidos e erro claro; ajustar com os arquivos reais anonimizados.
- [Banco troca `FITID` entre exportações] → a possível duplicata só pega lançamentos manuais; marcar também importados seria a evolução.
- [CSVs sobrepostos cortando um dia com compras idênticas] → a ordem `n` pode tratar uma nova como já importada; aceito.
- [Lançamentos antigos mudam saldo acumulado de metas] → aviso na tela; nada é gravado sem confirmação.
- [Pagamento de fatura no extrato duplica os itens da fatura] → no extrato é saída e vem marcado; a pessoa desmarca na revisão. Sem heurística por descrição nesta etapa.
- [1.000 linhas, cada uma recalculando saldo] → aceito para o limite; medir no teste de integração.

## Migration Plan

Migração Flyway só adiciona coluna anulável e índice; rollback do código não exige reverter o banco. Número da migração e do ADR: usar o próximo livre no momento do merge (há `V33`/ADR-0042 e `V34`/ADR-0043 em branches abertas; no planejamento, `V35` e ADR-0044).
