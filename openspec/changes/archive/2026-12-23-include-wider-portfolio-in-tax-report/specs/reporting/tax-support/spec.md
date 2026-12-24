# Spec Delta

## MODIFIED Requirements

### Requirement: Aviso de limitação no arquivo
O arquivo SHALL trazer, antes de qualquer valor, o aviso: "Este relatório é um apoio à declaração e não substitui os informes de rendimentos do banco, da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. Não inclui vendas, imposto retido, CNPJ das fontes nem itens excluídos. Ações, FIIs e Tesouro aparecem pelo custo de compra, proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são estimativas."

#### Scenario: PDF
- **WHEN** o relatório é gerado em PDF
- **THEN** o aviso aparece na primeira página, antes das tabelas

#### Scenario: XLSX
- **WHEN** o relatório é gerado em XLSX
- **THEN** o aviso está no topo da primeira aba

#### Scenario: Ano sem registros
- **WHEN** o usuário não tem rendas nem posições no ano
- **THEN** o arquivo é gerado com o aviso e as seções indicam que não há registros

### Requirement: Investimentos na data de referência
O relatório SHALL mostrar, na data de referência e em 31/12 do ano anterior, o custo de aquisição das ações e dos FIIs, em seções separadas, e o principal dos CDBs em aberto. A data de referência é 31/12 do ano, ou hoje (America/Sao_Paulo) no ano corrente, e MUST aparecer no arquivo.

#### Scenario: Ações pelo custo
- **GIVEN** um lote de 10 ações compradas a `30.00` em 2026
- **WHEN** o relatório de 2026 é gerado
- **THEN** a posição é `300.00` na data de referência e `0.00` em 31/12/2025, sem usar cotação

#### Scenario: CDB vencido no ano
- **WHEN** um CDB venceu durante o ano
- **THEN** ele não soma na posição da data de referência

#### Scenario: FII fora das ações
- **GIVEN** um lote cadastrado como FII
- **WHEN** o relatório é gerado
- **THEN** ele aparece só na seção de FIIs

### Requirement: Rendimento estimado de CDB
O relatório SHALL mostrar o rendimento bruto de cada CDB no ano, rotulado como estimado: o valor estimado no fim do período menos o valor estimado no início, considerando início da aplicação e vencimento.

#### Scenario: CDB iniciado no ano
- **WHEN** o CDB começou durante o ano
- **THEN** o rendimento é o valor estimado na data de referência menos o principal

## ADDED Requirements

### Requirement: LCI e LCA separadas do CDB
O relatório SHALL listar LCI e LCA fora da seção de CDB, com o produto, os mesmos valores de um CDB e o tratamento: "Isento" para emissão até 31/12/2026 e "Tributado" a partir de 01/01/2027.

#### Scenario: LCI isenta
- **GIVEN** uma LCI de `1000.00` iniciada em 2026
- **WHEN** o relatório de 2026 é gerado
- **THEN** ela aparece na seção de LCI e LCA como "Isento" e não na de CDB

### Requirement: Tesouro Direto pelo custo
O relatório SHALL listar cada compra de título em carteira no ano, com título, vencimento, data da compra, quantidade e o custo na data de referência e em 31/12 do ano anterior. Título vencido até a data MUST valer `0.00` nela.

#### Scenario: Compra no ano
- **GIVEN** 1.50 título comprado a `1000.00` em 2026, a vencer depois
- **WHEN** o relatório de 2026 é gerado
- **THEN** o custo é `1500.00` na data de referência e `0.00` em 31/12/2025

#### Scenario: Terceiro
- **WHEN** outro usuário tem títulos
- **THEN** eles não aparecem no arquivo

### Requirement: Poupança na data de referência
O relatório SHALL listar cada depósito feito até a data de referência, com o saldo estimado nela e em 31/12 do ano anterior e o rendimento estimado no ano.

#### Scenario: Depósito no ano
- **WHEN** o depósito foi feito durante o ano
- **THEN** o saldo anterior é `0.00` e o rendimento é o saldo de referência menos o depositado

#### Scenario: Depósito de anos anteriores
- **WHEN** o depósito é anterior ao ano
- **THEN** o rendimento é o saldo de referência menos o saldo de 31/12 anterior

### Requirement: Proventos do ano
O relatório SHALL listar os proventos pagos no ano até a data de referência, com data, ticker, tipo e valor bruto, e o total por tipo. Proventos MUST NOT somar no "Total de rendimentos".

#### Scenario: Totais por tipo
- **GIVEN** dividendos de `100.00` e `50.00` e JCP de `20.00` pagos no ano
- **WHEN** o relatório é gerado
- **THEN** os totais mostram `150.00` de dividendos e `20.00` de JCP, e o total de rendimentos não muda

#### Scenario: Fora do ano
- **WHEN** um provento foi pago em outro ano
- **THEN** ele não aparece

#### Scenario: Terceiro
- **WHEN** outro usuário tem proventos
- **THEN** eles não aparecem no arquivo
