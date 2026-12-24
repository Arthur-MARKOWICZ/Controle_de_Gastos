# Proposal

## Why

A #147 ampliou a carteira (Tesouro, LCI/LCA, poupança, FIIs e proventos), mas o relatório de apoio ao IR (#149) foi feito antes e não acompanhou: Tesouro, poupança e proventos ficam de fora, FIIs saem como "Ações" e LCI/LCA saem como "CDB", embora sejam isentas quando emitidas até 31/12/2026.

## What Changes

- Ações e FIIs passam a ter seções separadas.
- CDB e LCI/LCA passam a ter seções separadas; LCI/LCA indicam o produto e se são isentas.
- Nova seção Tesouro Direto, pelo custo de compra.
- Nova seção Poupança, com saldo e rendimento estimados.
- Nova seção Proventos do ano, pelo valor bruto, com total por tipo. Não entram no "Total de rendimentos".
- O aviso de limitação é atualizado no arquivo, na web e no Android.

Fora do escopo: vendas, imposto retido ou estimado, CNPJ das fontes, itens excluídos, resumo por período, formatos e endpoints.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `reporting/tax-support`: cobre toda a carteira registrada e muda o texto do aviso.

## Impact

- Backend: `investments` (leitura `InvestmentPositionsQuery`) e `reporting` (`PremiumReportService`).
- Web e Android: apenas o texto do aviso.
- API, MCP, desktop e banco: sem mudança de contrato nem migração.
- ADRs: 0047 (carteira ampliada e tributação) sem mudança; 0048 (relatórios leem investimentos) descreve o que a consulta passa a expor.
