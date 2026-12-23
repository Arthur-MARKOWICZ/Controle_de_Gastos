# ADR-0044: Importação de extrato e fatura por arquivo

- Status: aceito
- Data: 2026-12-22
- Issue: #146 (etapa 1)

## Contexto

Lançar gasto a gasto é o maior atrito do produto. Importar extrato e fatura por arquivo resolve a
maior parte sem operador externo nem custo por usuário. Arquivo bancário é dado financeiro detalhado.

## Decisão

- Contrato em duas chamadas, sem sessão de importação no servidor:
  `POST /api/v1/imports/preview` (multipart `file` e `source` `STATEMENT`/`CARD`) e
  `POST /api/v1/imports` (linhas escolhidas, valor como string decimal).
- O arquivo (até 512 KB e 1.000 transações) é processado em memória e **não é retido**: os limites
  de multipart impedem arquivo temporário na API e o `client_body_buffer_size 1m` impede no nginx. Nome, descrições e valores não vão para log.
- Parser próprio do subconjunto de OFX e CSV necessário, sem dependência nova e sem parser de XML.
- Só saídas viram `EXPENSE`, apenas em verbas próprias, em uma transação por lote.
- `ledger_entry.import_fingerprint` (SHA-256 de `conta|FITID`, ou de data, valor, descrição e
  ordem entre iguais) com índice único parcial em `(author_id, import_fingerprint)`. Na descrição
  da chave só maiúsculas, acentos e espaços são ignorados; os números contam. Autor e dono
  coincidem nos gastos importados, porque a edição só move entre verbas do mesmo proprietário.
  Excluídos logicamente continuam contando.

## Consequências

- Reimportar o mesmo arquivo não duplica; confirmação concorrente responde `409`.
- A impressão digital sai na exportação do titular e é apagada junto com o lançamento na exclusão
  da conta.
- O cliente pode forjar a impressão digital, afetando somente a deduplicação dos próprios dados.
- CSV varia por banco: só cabeçalhos conhecidos são aceitos, até haver amostras reais anonimizadas.
- Open Finance (etapa 2) exige ADR próprio.
