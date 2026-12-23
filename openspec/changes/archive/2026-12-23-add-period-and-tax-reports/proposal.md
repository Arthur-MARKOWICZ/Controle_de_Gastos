# Proposal

## Why

A issue #149 (plano de monetização) pede relatórios que justifiquem o plano pago. Hoje há três recortes em CSV/XLSX, sem visão mensal ou anual, sem comparativo, sem PDF e sem apoio ao imposto de renda. O `GET /export` é portabilidade LGPD em JSON e não é relatório.

## What Changes

- Novo relatório por período (um mês ou até um ano) em PDF e XLSX, com comparativo mês a mês.
- Novo relatório de apoio à declaração de imposto de renda, por ano, em PDF e XLSX, **somente com o que já existe no app**, com aviso explícito dessa limitação no arquivo, na web e no Android.
- Os relatórios novos passam pelo ponto de verificação premium (ADR-0043), que hoje libera todas as contas.
- Valores nos XLSX passam a ser células numéricas, inclusive nos três relatórios atuais (hoje são texto e o Excel não soma).
- Web e Android ganham os dois relatórios; o Android compartilha o PDF.

Fora do escopo: registro de vendas, proventos, imposto retido ou CNPJ de fontes; cálculo de imposto devido ou preenchimento do programa da Receita; cobrança e planos; gráficos nos arquivos; envio por e-mail ou agendamento; desktop, MCP (só os tipos gerados mudam) e validação em iOS.

## Capabilities

### New Capabilities
- `reporting/period-summary`: relatório mensal e anual com comparativo entre meses.
- `reporting/tax-support`: relatório de apoio ao imposto de renda e suas limitações.
- `reporting/report-files`: formatos, valores numéricos, acesso premium e privacidade dos arquivos.
- `ui-web/reports`: os novos relatórios na web.
- `ui-mobile/reports`: os novos relatórios no Android, com compartilhamento.

### Modified Capabilities

Nenhuma.

## Impact

- Backend: módulo `reporting` passa a consultar `income` e `investments`; dois endpoints novos; dependência nova para gerar PDF.
- ADRs: novo ADR-0048, que emenda o ADR-0034 (hoje nenhum módulo do orçamento depende de `investments`). Restringem a mudança: ADR-0028 (consumo x alocação), ADR-0041 (dependente fora dos relatórios) e ADR-0043 (ponto premium).
- Contrato: `docs/api/openapi.yaml` e tipos gerados.
- Sem tabela, migração, cache ou fila.
