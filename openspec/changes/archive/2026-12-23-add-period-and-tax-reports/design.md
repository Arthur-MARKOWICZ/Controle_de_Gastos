# Design

## Context

`reporting` monta um `ReportDocument` (uma tabela de strings) e escreve CSV ou XLSX com Apache POI, sem gravar nada. Ele lê só `ledger` (`LedgerReportingQuery`, que já aplica acesso e exclui dependente). `ModularityTest` e o ADR-0034 impedem qualquer módulo de depender de `investments`. Ver `proposal.md`.

## Goals / Non-Goals

**Goals:** dois relatórios novos em PDF e XLSX, pelo mesmo caminho dos atuais, sem tabela, cache ou fila.

**Non-Goals:** layout gráfico, modelos configuráveis, geração assíncrona, novos dados de domínio.

## Decisions

- **ADR-0048: `reporting` passa a ler `investments`** por uma interface nomeada só de leitura. `investments` segue sem depender de ninguém além de `identity` e `shared`, e nenhum outro módulo depende dele. Alternativas: relatório de IR dentro de `investments` (exigiria `investments` → `income`, pior) ou montar o arquivo no cliente (duas implementações e regra fora da API).
- **Leitura de investimentos:** a interface devolve lotes e CDBs do usuário autenticado e o valor estimado do CDB numa data dada, reutilizando `CdbPosition.estimatedValue(date, rates)`. Nada de cotação.
- **Renda:** `IncomeQuery.findEffective(userId, mês)` mais as rendas extras ativas; sem consulta nova no `ledger` além de `activeEntries` desde o mês anterior ao intervalo.
- **Documento com seções:** `ReportDocument` passa a ter título, aviso opcional e uma lista de tabelas (abas no XLSX, blocos no PDF). Células são texto ou número (`BigDecimal`/inteiro). Os três relatórios atuais viram um documento de uma tabela; o CSV continua igual, com vírgula decimal.
- **`double` só na escrita da célula:** o POI não aceita `BigDecimal`. A conversão acontece no último passo, sem aritmética, com formato `#,##0.00`; o XLSX guarda número em ponto flutuante de qualquer forma.
- **PDF com OpenPDF** (LGPL/MPL, tabelas com quebra de página e cabeçalho repetido), versão estável atual. PDFBox exigiria desenhar as tabelas à mão.
- **Contrato:** `GET /api/v1/reports/period-summary?from&to&format=pdf|xlsx` e `GET /api/v1/reports/tax-support?year&format=pdf|xlsx`. Erros como os atuais; 403 `PREMIUM_REQUIRED` via `PremiumAccess`.
- **Formato por tipo:** `ReportType` declara os formatos aceitos.
- **Clientes:** web e Android estendem as telas atuais; o texto do aviso é repetido neles (é fixo) e conferido por teste. Android só acrescenta `application/pdf` ao compartilhamento.
- **Fora:** desktop e MCP não ganham tela nem ferramenta (só tipos gerados); iOS é preservado no KMP, sem validação.

## Risks / Trade-offs

- [Usuário trata o apoio ao IR como informe oficial] → aviso no arquivo e nos clientes, coberto por teste.
- [Renda informada pode ser líquida e não a tributável] → o arquivo a chama de "renda informada no app".
- [Item excluído some de anos passados] → dito no aviso.
- [Fontes padrão do PDF não têm emoji] → caracteres fora do WinAnsi podem sumir do nome da verba; o teste cobre acentos.
- [Arquivo gerado em memória] → limitado a 12 meses por verba.

## Migration Plan

Sem migração. Rollback é voltar a versão; clientes antigos seguem usando os três relatórios.
