# Proposal

## Why

Nenhum tipo de verba acompanha os gastos de uma viagem: `LIMIT` e `FIXED` reiniciam a cada mês e partem ao meio uma viagem que cruza dois meses, `SAVINGS_TARGET` exige valor-alvo e serve para guardar dinheiro, e todo o app só aceita BRL. A issue #194 pede uma verba própria para viagem, com planejamento opcional, moeda escolhida pela pessoa e divisão entre quem viaja junto.

## What Changes

- Novo propósito de verba `TRAVEL` ("Viagem"), criado, editado e arquivado pela API, web e Android.
- **Valor planejado opcional**, sem teto e que pode ser ultrapassado: o gasto nunca é bloqueado e a interface mostra quanto passou.
- **Sem vínculo com a renda mensal:** não reserva renda, não altera o valor não alocado e não é validada contra ela.
- **Uma moeda por viagem**, escolhida em lista fechada na criação (BRL por padrão), sem conversão. Fica travada depois do primeiro lançamento.
- O total acumula entre os meses até o arquivamento; datas de início e fim são opcionais e só informativas.
- **Compartilhamento desde a primeira versão**, com divisão só em partes iguais e acerto que cobre a viagem inteira por padrão, na moeda da viagem.
- Totais em BRL (histórico, linha do tempo, fechamento, relatórios) deixam de fora viagens em outra moeda, que ganham subtotal por moeda. Viagens em BRL entram nos totais de gastos como qualquer gasto.
- As respostas de verbas, lançamentos, acerto e pendências passam a informar a moeda da verba. Para verbas existentes, continua `BRL`.
- Desktop e MCP exibem viagens e registram gastos na moeda correta, mas não criam viagens.

### Fora de escopo

- Cotação e conversão entre moedas, manual ou automática.
- Mais de uma moeda na mesma viagem.
- Moedas sem duas casas decimais (ex.: JPY, CLP, PYG), porque todo o contrato monetário usa duas casas.
- Dividir um gasto só entre parte dos membros e registrar gasto pago por outra pessoa.
- Recorrências, aportes, alocação de patrimônio e sugestão de lançamento em viagem de moeda estrangeira.
- Criar viagens pelo desktop ou pelo MCP.
- Validação em iOS.

## Capabilities

### New Capabilities

- `envelopes/travel-envelope`: verba de viagem — plano opcional, moeda, período, total acumulado, independência da renda, autorização e isolamento entre moedas.

### Modified Capabilities

- `sharing/income-split`: viagem aceita só divisão em partes iguais.
- `sharing/settlement`: acerto de viagem cobre a viagem inteira por padrão e informa a moeda.
- `ledger/history-search`: `matchedTotal` soma só BRL, com subtotais por moeda estrangeira.
- `ledger/timeline`: totais só em BRL, com subtotais por moeda, e eventos de edição na moeda da verba.
- `ledger/month-closing`: viagem não gera sinais nem estouro, e moeda estrangeira fica fora do resumo.
- `ledger/recurring-entries`: recorrência recusada em viagem.
- `ledger/statement-import`: extrato em BRL não entra em viagem de outra moeda.
- `ledger/expense-suggestions`: viagem em outra moeda fica fora das sugestões.
- `reporting/period-summary`: tabela própria para viagens em outras moedas.
- `notifications/event-alerts`: alerta quando a viagem passa do planejado.
- `privacy/data-export`: a cópia inclui os dados da viagem e a moeda.
- `ui-web/envelope-card`: card e formulário de viagem.
- `ui-web/shared-envelope-management`: acerto e pendências na moeda da viagem.
- `ui-mobile/cartao-de-verba`: card e formulário de viagem no Android.
- `ui-mobile/shared-envelope-management`: acerto e pendências na moeda da viagem.
- `ui-desktop/envelopes`: exibição e lançamento na moeda da viagem.
- `mcp/read-tools`: consultas informam a moeda e os subtotais.
- `mcp/write-tools`: confirmação e registro de gasto na moeda da verba.

## Impact

- **ADRs:** exige o novo ADR-0056 (moeda por verba). Complementa ADR-0006 (moeda fixa BRL), ADR-0007 (saldo e lançamento), ADR-0022 (acúmulo entre meses), ADR-0037 (OpenAPI) e ADR-0041 de verbas compartilhadas (divisão e acerto). `docs/ideas/fundacao-tecnica.md` lista "mais de uma moeda" como fora do MVP, e `AGENTS.md` trata dinheiro como BRL: ambos precisam ser atualizados.
- **Banco:** migration `V54` com o novo propósito e colunas em `envelope`.
- **Backend:** módulos `envelopes`, `ledger`, `sharing`, `reporting`, `notifications` e `privacy`.
- **Contrato:** campos novos e `currency` com mais de um valor possível; OpenAPI e tipos dos clientes regenerados.
- **Clientes:** web, Android, desktop e MCP, que hoje formatam e enviam BRL fixo.
- **Privacidade:** `docs/privacy/inventario-de-dados.md` passa a citar moeda, planejado e datas da viagem.
- **Issue:** GitHub #194.
