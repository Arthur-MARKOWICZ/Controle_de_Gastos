# ADR-0041: Verbas compartilhadas avançadas

## Status

Aceito. Complementa o [ADR-0026](0026-compartilhamento-de-verbas-com-participantes.md).

## Data

2026-12-21

## Contexto

O ADR-0026 deixou a verba compartilhada assimétrica: só o proprietário abastece e todo
participante registra gastos sem controle. Casais e famílias precisam dividir o custo
de forma justa, saber quem deve a quem e controlar quem tem menos autonomia (filho
com mesada). Essas funções sustentam o plano pago (issue #143); a cobrança fica fora.

## Decisão

- **Sem módulo novo.** Regras, divisão, acerto e aprovação ficam em `sharing`;
  `envelopes` guarda só as colunas; `ledger` ganha uma porta de saída (`ExpenseGate`) e
  uma de leitura (`LedgerSharingPort`) para o `sharing` não ser dependência do ledger:
  o ledger só conhece a interface, quem a implementa é o `sharing`. Sem cache, fila ou
  microserviço.
- **Dados (migração V32).** `envelope`: `split_mode` (`EQUAL` padrão),
  `approval_threshold` (nulo = sem aprovação) e os consentimentos de renda do
  proprietário (ele não tem linha em `envelope_participant`).
  `envelope_participant`: `profile` (`MEMBER` padrão, `DEPENDENT`), `approval_limit`,
  `monthly_allowance` e os consentimentos `income_use_consent_at` e
  `income_display_consent_at`. Tabelas novas: `pending_expense` e `settlement_payment`.
- **Perfis.** `MEMBER` mantém o comportamento do ADR-0026 e entra na divisão e no
  acerto. `DEPENDENT` só registra `EXPENSE`, lê só os próprios lançamentos e pendências
  e recebe `403` em divisão, acerto, participantes e regras. O filtro de leitura é
  aplicado nas consultas do ledger (listagem, histórico, feed e relatórios).
- **Consentimento de renda (LGPD).** Dois consentimentos separados, por verba e
  revogáveis, dados só pelo próprio titular: usar a renda na divisão e exibir o valor
  aos outros. Exibir exige usar. Remover o participante apaga os consentimentos dele.
  A renda nunca aparece em resposta a terceiros sem exibição, em log ou em evento.
  Inferência pela razão entre partes, com dois participantes, é aceita e avisada no texto
  do consentimento.
- **Divisão.** Calculada na hora, nunca persistida. Pesos iguais (`EQUAL`) ou a renda
  mensal do mês (`INCOME_PROPORTIONAL`); partes em duas casas, arredondadas para baixo, com
  o resto de centavos ao maior peso (empate: primeiro por ordem de convite), de modo que a
  soma seja exatamente a meta. Faltando consentimento ou renda de algum `MEMBER`, `409`
  `INCOME_CONSENT_MISSING` com a lista de quem falta, sem valores.
- **Acerto.** Saldo = pago − parte justa por `MEMBER` no período; transferências pelo
  maior devedor com o maior credor. O credor registra o recebimento (`settlement_payment`),
  limitado à dívida atual; é só registro, não move dinheiro.
- **Aprovação.** Gasto de participante acima do limite efetivo (limite do perfil, senão o
  da verba) ou que estoure a mesada (só gastos não aprovados contam) fica em
  `pending_expense`, responde `202` e não toca o ledger. Aprovar cria o lançamento com o
  solicitante como autor e a data original; rejeitar muda só o status; só o proprietário
  decide e uma segunda decisão responde `409`. Eventos `PendingExpenseCreated` e
  `PendingExpenseDecided` (sem valor nem descrição) alimentam o alerta
  `EXPENSE_PENDING_APPROVAL` do proprietário em `notifications`.
- **Contrato.** Endpoints novos sob `/api/v1/envelopes/{id}`; OpenAPI regenerado
  (ADR-0037); web e Android consomem o contrato. iOS preservado, sem declarar teste.

## Alternativas consideradas

- Lançamento pendente dentro do ledger: poluiria saldos e relatórios.
- Tabela de papéis genérica com permissões livres: excessivo para dois perfis.
- Mostrar a renda sempre aos participantes: viola o consentimento exigido.
- Persistir a divisão: revogar consentimento deixaria valores obsoletos.

## Consequências

- Mudar um `MEMBER` para `DEPENDENT` altera acertos retroativos do período; a interface
  avisa.
- Excluir a conta apaga os pendentes do titular e as linhas de participação (com os
  consentimentos); lançamentos aprovados mantêm o `author_id` (ADR-0023).
- A cobrança do plano pago fica para outra issue; hoje as funções estão disponíveis a
  quem já usa compartilhamento.

## Adendo: leitura do consentimento e indicadores do card

- `GET /api/v1/envelopes/{id}/participants/me/income-consent` devolve o consentimento vigente do
  próprio usuário (proprietário ou participante), para a interface não abrir sempre desmarcada.
- As respostas de verbas e do resumo do ledger ganham `shared` e `pendingApprovalCount` (zero para
  quem não é proprietário). A contagem vem de uma porta (`PendingApprovalCounter`) definida em
  `envelopes` e implementada por `sharing`, sem criar dependência circular entre módulos.
