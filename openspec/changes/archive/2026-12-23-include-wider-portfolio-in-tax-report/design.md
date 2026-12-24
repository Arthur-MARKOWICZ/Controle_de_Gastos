# Design

## Context

`reporting` só lê investimentos por `InvestmentPositionsQuery` (ADR-0048), que hoje expõe lotes e CDBs sem o tipo. As entidades da #147 já têm o que o relatório precisa.

## Goals / Non-Goals

**Goals:** cobrir a carteira registrada sem tabela, endpoint ou dependência nova.

**Non-Goals:** ver "Fora do escopo" em proposal.md. MCP e desktop não mudam.

## Decisions

- **Ampliar `InvestmentPositionsQuery`** com os tipos de ativo e produto e as leituras de Tesouro, poupança e proventos. Os tipos saem em registros próprios da consulta, sem expor `investments.domain`. Alternativa (reusar os services das telas) recusada: eles calculam cotação, preço e líquido, que o relatório não usa.
- **Tesouro pelo custo**, como as ações: o app guarda só o último preço de cada título, então não há valor histórico em 31/12.
- **Poupança por `SavingsYield.balance`** nas duas datas, com a série de taxas já gravada.
- **Isenção de LCI/LCA** decidida pela mesma data de corte de `IncomeTaxRules`, sem repetir a constante.
- **Proventos só brutos.** O IR calculado pelo app é estimativa, não imposto retido registrado.
- **Proventos fora do "Total de rendimentos"**: a tributação varia por tipo e amortização é devolução de capital.

## Risks / Trade-offs

- [Período de poupança sem taxa conhecida não é creditado] → o valor já é rotulado como estimado.
- [Itens excluídos somem do ano] → está no aviso.
- [Regras de IR mudam] → a data de corte fica só em `IncomeTaxRules`.
