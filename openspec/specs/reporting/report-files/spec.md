# reporting/report-files Specification

## Purpose

Definir formatos, conteúdo numérico, acesso e privacidade dos arquivos de relatório entregues aos clientes.

## Requirements

### Requirement: Formatos dos relatórios novos
O relatório por período e o de apoio ao IR SHALL ser oferecidos em PDF e XLSX. Os três relatórios anteriores MUST continuar em CSV e XLSX.

#### Scenario: Formato não oferecido
- **WHEN** um relatório novo é pedido em CSV, ou um antigo em PDF
- **THEN** o sistema responde 400

### Requirement: Valores numéricos em XLSX
Em todo XLSX, valores monetários e contagens SHALL ser células numéricas, com duas casas para dinheiro.

#### Scenario: Soma na planilha
- **WHEN** um valor de `1234.56` é exportado em XLSX
- **THEN** a célula é numérica, vale 1234.56 e pode ser somada

#### Scenario: Texto parecido com fórmula
- **WHEN** o nome de uma verba começa com `=`
- **THEN** a célula é texto e não é avaliada como fórmula

### Requirement: Acesso premium aos relatórios novos
O sistema SHALL consultar o ponto de verificação premium nos relatórios novos e responder 403 `PREMIUM_REQUIRED` quando negado. Os três relatórios anteriores MUST continuar livres.

#### Scenario: Acesso negado
- **WHEN** a verificação nega o usuário
- **THEN** o relatório novo responde 403 `PREMIUM_REQUIRED` e um relatório anterior continua respondendo

### Requirement: Privacidade dos arquivos
Os endpoints de relatório SHALL exigir autenticação, responder com `Cache-Control: no-store`, e o sistema MUST NOT gravar o arquivo no servidor nem registrar seu conteúdo em logs.

#### Scenario: Sem autenticação
- **WHEN** um relatório é pedido sem sessão válida
- **THEN** o sistema responde 401
