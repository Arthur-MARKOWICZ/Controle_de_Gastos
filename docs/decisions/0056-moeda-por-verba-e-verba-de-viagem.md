# ADR-0056: Moeda por verba e verba de viagem

## Status

Aceito. Emenda o [ADR-0006](0006-valores-monetarios-decimais-e-renda-mensal.md) (moeda fixa em BRL).
Complementa o [ADR-0007](0007-gastos-registro-saldo-e-ux.md) (saldo e lançamento), o
[ADR-0022](0022-saldo-mensal-sem-carry-para-limite-e-compromisso.md) (acúmulo entre meses), o
[ADR-0037](0037-contrato-openapi-gerado-do-codigo.md) (OpenAPI) e o
[ADR-0041](0041-verbas-compartilhadas-avancadas.md) (divisão e acerto).

## Data

2026-12-29

## Contexto

Nenhuma natureza de verba acompanha uma viagem: `LIMIT` e `FIXED` reiniciam a cada mês,
`SAVINGS_TARGET` exige valor-alvo e serve para guardar dinheiro, e todo o contrato aceita só BRL
(issue #194). Quem viaja quer planejar se quiser, gastar na moeda do destino e dividir com quem foi
junto.

## Decisão

- **Propósito novo `TRAVEL`.** Nome obrigatório; planejado, início e fim opcionais. O planejado não
  tem teto e pode ser ultrapassado: o gasto nunca é bloqueado (ADR-0007). As datas são só
  informativas. O propósito não muda depois de criado, nem outra verba vira viagem.
- **Nenhum vínculo com a renda.** A base é zero: a viagem não reserva renda, não é validada contra
  ela e fica fora do alocado, do não alocado, do saldo acumulado e da projeção.
- **Total da viagem inteira.** Soma os gastos ativos sem recorte de mês. Ao contrário do ADR-0022, não
  há reinício nem base mensal. `available` é planejado menos gasto, ou `0.00` sem planejado.
- **A moeda pertence à verba** (`envelope.currency`), não ao lançamento. `Money` continua sendo só o
  valor decimal de duas casas. Em toda resposta ligada a uma verba, a moeda vem da verba, **nunca de
  `Money.currency()`**.
- **Lista fechada** (`EnvelopeCurrency`): `BRL`, `USD`, `EUR`, `GBP`, `ARS`, `UYU`, `PEN`, `COP`, `MXN`,
  `BOB`, `CAD`, `AUD` e `CHF`. Só moedas com duas casas, porque o contrato monetário usa duas casas.
  Um CHECK no banco espelha a lista. Fora de `TRAVEL`, a moeda é sempre BRL.
- **Sem conversão.** Valor em moeda diferente da verba responde `400 CURRENCY_MISMATCH`, ao registrar,
  editar, mover ou importar.
- **Trava da moeda.** A moeda muda só enquanto a viagem nunca teve lançamento (contando os excluídos e
  os que saíram para outra verba) nem tem gasto pendente; depois, `409 CURRENCY_LOCKED`. A troca e o
  lançamento travam a linha da verba, porque inserir um lançamento não altera a versão dela. A resposta
  traz `currencyLocked`, para o cliente não depender do erro.
- **Totais nunca misturam moedas.** `Envelope.countsInBrlTotals()` é o único critério para uma verba
  entrar em soma que atravessa verbas; as consultas SQL filtram pela mesma coluna. As outras moedas
  saem em subtotais próprios (`foreignTotals`, `foreignExpenses` e tabela separada no relatório).
  Viagem em BRL entra nos totais de gastos como qualquer gasto.
- **Compartilhamento só em partes iguais.** `INCOME_PROPORTIONAL` é recusado e a renda dos membros não é
  lida. Sem período, o acerto cobre a viagem inteira, na moeda dela.
- **Alerta.** Passar do planejado usa `NEGATIVE_BALANCE`, com a referência fixa no mês de criação da
  viagem, para um gasto de outro mês resolver o mesmo alerta. `GET /api/v1/alerts` devolve
  `envelopePurpose` (sem valor nem moeda) para o cliente dizer que a viagem passou do planejado, sem
  citar mês nem saldo negativo.
- **Terceiro recebe `404`** em qualquer operação sobre a viagem.
- **Clientes.** Web e Android criam e editam. Desktop e MCP só exibem e registram gastos.

## Alternativas consideradas

- **Reusar `SAVINGS_TARGET` ou `LIMIT`:** exigiria exceções em alvo obrigatório, reinício mensal,
  metas, projeção e fechamento.
- **Moeda em cada lançamento:** permitiria várias moedas por viagem, fora do escopo, e obrigaria toda
  soma por verba a agrupar.
- **`Money` com moeda:** é o modelo mais seguro, mas o conversor JPA de uma coluna e as centenas de usos
  de `Money.brl` tornariam a mudança muito maior que a funcionalidade. Rever se surgir uma segunda
  funcionalidade com mais de uma moeda.
- **Cotação e conversão:** exigiriam provedor, data de referência e arredondamento; o valor em reais
  dependeria de uma cotação que a pessoa não pagou.
- **Tipo de alerta novo:** exigiria preferência nova em todos os clientes, sem ganho.

## Consequências

- Uma soma nova que atravesse verbas precisa usar o critério acima. Há um teste com viagem em outra
  moeda para cada total existente.
- JPY, CLP e PYG ficam de fora; aceitá-las exige rever a escala monetária.
- Um app Android antigo mostra viagem em euro com "R$", mas o lançamento é recusado. O Android deve ser
  publicado antes de divulgar a funcionalidade.
- Viagem arquivada não permite consultar o acerto, como as outras verbas; os clientes avisam antes.
- Depois da migração `V54`, havendo viagens, o backend anterior não lê `TRAVEL`: corrige-se para a
  frente, sem voltar a imagem.
- A natureza ganha cor própria nos três canais (`DESIGN.md`, seção 2.2).
- iOS preservado, sem declarar teste.
