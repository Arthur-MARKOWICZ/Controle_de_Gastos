# Spec Delta

## MODIFIED Requirements

### Requirement: Aviso de limitação no arquivo
O arquivo SHALL trazer, antes de qualquer valor, o aviso: "Este relatório é um apoio à declaração e não substitui os informes de rendimentos do banco, da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. As vendas só reduzem as posições, sem apurar ganho nem imposto. Não inclui imposto retido, CNPJ das fontes nem itens excluídos. Ações, FIIs, Fiagros e Tesouro aparecem pelo custo de compra, proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são estimativas."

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
O relatório SHALL mostrar, na data de referência e em 31/12 do ano anterior, o custo de aquisição das ações, dos FIIs e dos Fiagros, em seções separadas, e o principal dos CDBs em aberto. A data de referência é 31/12 do ano, ou hoje (America/Sao_Paulo) no ano corrente, e MUST aparecer no arquivo.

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

#### Scenario: Fiagro em seção própria
- **GIVEN** um lote cadastrado como Fiagro
- **WHEN** o relatório é gerado
- **THEN** ele aparece só na seção de Fiagros

#### Scenario: Venda parcial
- **GIVEN** 10 ações compradas a `30.00` e 4 vendidas no ano
- **WHEN** o relatório é gerado
- **THEN** a posição na data de referência é `180.00`
