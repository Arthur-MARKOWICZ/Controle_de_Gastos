# ADR-0048: Relatórios passam a ler investimentos

## Status

Aceito. Emenda o [ADR-0034](0034-modulo-de-investimentos.md).

## Data

2026-12-23

## Contexto

A issue #149 pede um relatório de apoio à declaração de imposto de renda, que junta
rendas (módulo `income`) e posições (módulo `investments`). O ADR-0034 proíbe qualquer
módulo de depender de `investments`.

## Decisão

- `reporting`, e só ele, pode depender de `investments`, pela interface nomeada de
  leitura `investments :: positions` (`InvestmentPositionsQuery`): compras de ações,
  FIIs e Tesouro, CDBs, LCIs, LCAs, depósitos de poupança e proventos do usuário
  autenticado, com o valor estimado de CDB, LCI, LCA e poupança em duas datas.
  Sem cotação nem preço de título.
- `investments` continua dependendo apenas de `identity` e `shared`.
- Os relatórios novos (por período e apoio ao IR) passam pelo `PremiumAccess`
  ([ADR-0043](0043-assinaturas-contas-a-pagar-e-ponto-premium.md)).
- O PDF é gerado com OpenPDF (LGPL/MPL); o XLSX segue com Apache POI. Nada é gravado
  no servidor: sem tabela, cache ou fila.

## Alternativas consideradas

- **Relatório de IR dentro de `investments`.** Rejeitada: exigiria `investments` depender
  de `income`, o que é pior para o isolamento.
- **Montar o arquivo no cliente.** Rejeitada: duas implementações e regra fora da API.
- **PDFBox.** Rejeitada: as tabelas teriam de ser desenhadas à mão.

## Consequências

- `ModularityTest` passa a exigir que `reporting` seja o único dependente de `investments`.
- Contrato: `GET /api/v1/reports/period-summary` e `GET /api/v1/reports/tax-support`.
- O relatório por período não lê `investments`; o aviso do apoio ao IR diz o que falta.
