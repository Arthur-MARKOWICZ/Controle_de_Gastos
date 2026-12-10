## ADDED Requirements

### Requirement: Period summary strip
A visão Linha do tempo SHALL mostrar no topo uma faixa com "Entradas", "Saídas" e "Saldo" do período filtrado, usando `totals` da primeira página, formatados em BRL. O saldo negativo MUST aparecer com sinal "−", não só por cor. Com o feed vazio a faixa mostra "R$ 0,00" nos três.

#### Scenario: Faixa com totais do período
- **GIVEN** a API devolve `totals` com `income` "5200.00", `expenses` "1842.30" e `balance` "3357.70"
- **WHEN** a pessoa abre a linha do tempo
- **THEN** a faixa mostra "Entradas R$ 5.200,00", "Saídas R$ 1.842,30" e "Saldo R$ 3.357,70"

#### Scenario: Saldo negativo
- **GIVEN** `balance` "-120.00"
- **WHEN** a faixa renderiza
- **THEN** o saldo aparece como "−R$ 120,00"

#### Scenario: Filtro atualiza a faixa
- **GIVEN** a faixa mostra os totais do mês
- **WHEN** a pessoa ativa o chip "Renda extra"
- **THEN** a timeline é consultada com `types` "INCOME" e a faixa mostra os novos totais

#### Scenario: Carregar mais não muda a faixa
- **GIVEN** a faixa mostra "Saídas R$ 1.842,30" e há `nextCursor`
- **WHEN** a pessoa aciona "Carregar mais" e a API devolve `totals` `null`
- **THEN** a faixa continua com "Saídas R$ 1.842,30"

#### Scenario: Erro não mostra valores
- **WHEN** a primeira consulta falha
- **THEN** o aviso de erro aparece e a faixa não mostra valores

### Requirement: Period summary follows filters and states
A faixa MUST refletir `from`, `to`, `types` e `q` da página, ser atualizada quando um filtro muda e MUST NOT mudar ao carregar mais páginas. Em carregamento mostra um esqueleto e em erro MUST NOT mostrar valores. A mudança dos totais MUST ser anunciada em região `aria-live="polite"`.

#### Scenario: Anúncio da mudança
- **GIVEN** a faixa mostra os totais do mês
- **WHEN** a pessoa ativa um chip e os totais mudam
- **THEN** a região `aria-live` anuncia os novos totais
