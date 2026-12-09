# timeline Specification

## Purpose
Feed cronológico somente leitura que une gastos e rendas extras visíveis à pessoa autenticada, paginado por cursor para não duplicar nem perder itens entre páginas.

## Requirements

### Requirement: Unified timeline of expenses and incomes
A API SHALL expor `GET /api/v1/timeline` com `from` e `to` obrigatórios (datas ISO, `from` não posterior a `to`). A resposta MUST conter os gastos ativos visíveis à pessoa e as rendas extras ativas do próprio titular cuja data esteja no período, em ordem `occurredAt` desc, depois `createdAt` desc, depois `id` desc. Cada item MUST trazer `id`, `type`, `occurredAt`, `createdAt`, `amount` (string decimal com duas casas) e `description`; gastos também trazem `envelopeId` e `authorId`. Itens excluídos MUST NOT aparecer.

#### Scenario: Gastos e rendas intercalados por data
- **GIVEN** o titular tem o gasto "Mercado" de "86.40" em 2026-12-09, a renda extra "13º salário" de "1200.00" em 2026-12-08 e o gasto "Uber" de "34.50" em 2026-12-08 registrado depois dela
- **WHEN** ele consulta a linha do tempo de 2026-12-01 a 2026-12-09
- **THEN** os itens vêm na ordem "Mercado", "Uber", "13º salário"
- **AND** os valores são strings com duas casas

#### Scenario: Item excluído não aparece
- **GIVEN** o titular excluiu um gasto e uma renda extra do período
- **WHEN** ele consulta a linha do tempo
- **THEN** nenhum dos dois aparece

#### Scenario: Período inválido
- **WHEN** a pessoa consulta com `from` posterior a `to` ou com data que não é ISO
- **THEN** a API responde 400 com mensagem em português

### Requirement: Stable cursor pagination
A resposta SHALL trazer `items` e `nextCursor`; `nextCursor` é nulo quando não há mais itens. O cursor MUST ser opaco para o cliente e codificar a posição do último item `(occurredAt, createdAt, id)`. A página seguinte MUST conter só itens estritamente depois dessa posição na ordem do feed, sem duplicar nem perder item, inclusive com empate de `occurredAt` e `createdAt` e quando itens novos são registrados entre as chamadas. `size` MUST ter padrão 20 e máximo 100; valor fora de 1..100 ou cursor inválido resulta em 400. O endpoint MUST NOT aceitar `page`.

#### Scenario: Percorrer o feed sem duplicar nem perder
- **GIVEN** 5 itens no período, três deles com a mesma data e o mesmo `createdAt`
- **WHEN** a pessoa percorre o feed com size 2 seguindo `nextCursor` até ele ser nulo
- **THEN** recebe os 5 itens exatamente uma vez, na ordem do feed

#### Scenario: Item novo entre páginas não desloca a página
- **GIVEN** a pessoa leu a primeira página de size 2
- **WHEN** um gasto mais recente é registrado e ela pede a página seguinte com o cursor
- **THEN** a segunda página continua do item seguinte ao último lido, sem repetir nenhum

#### Scenario: Cursor inválido
- **WHEN** a pessoa envia cursor "abc"
- **THEN** a API responde 400

#### Scenario: Tamanho fora do limite
- **WHEN** a pessoa envia size "0" ou "101"
- **THEN** a API responde 400

### Requirement: Timeline filters
A API SHALL aceitar `types` (lista separada por vírgula de `EXPENSE` e `INCOME`; ausente ou vazio equivale a todos), `q` (descrição contém o termo, sem diferenciar caixa, com `%` e `_` literais, espaços nas pontas ignorados, máximo 140 caracteres) e `author` (`ME` ou `OTHERS`). Valor desconhecido em `types` ou `author`, ou `q` longo demais, MUST resultar em 400. Rendas extras têm como autor o próprio titular: entram com `ME` e saem com `OTHERS`. O termo `q` MUST NOT ser registrado em logs.

#### Scenario: Só rendas
- **GIVEN** o titular tem gastos e rendas extras no período
- **WHEN** ele consulta com types "INCOME"
- **THEN** a lista contém só rendas

#### Scenario: Busca textual
- **GIVEN** o titular tem o gasto "Farmácia São João" e a renda "Freela"
- **WHEN** ele consulta com q "farmácia"
- **THEN** a lista contém só o gasto "Farmácia São João"

#### Scenario: Filtro de autor
- **GIVEN** a verba "Casa" do titular tem um gasto lançado por ele e outro pela participante, e o titular tem uma renda extra
- **WHEN** o titular consulta com author "OTHERS"
- **THEN** a lista contém só o gasto lançado pela participante
- **AND** com author "ME" contém o gasto dele e a renda extra

#### Scenario: Tipo desconhecido
- **WHEN** a pessoa consulta com types "FOO"
- **THEN** a API responde 400

### Requirement: Timeline authorization
O feed SHALL mostrar gastos das verbas em que a pessoa é dona ou participante, e rendas extras só do próprio titular. Participantes e terceiros MUST NOT ver rendas de outra pessoa. Sem sessão, a API MUST responder 401.

#### Scenario: Participante vê gastos da verba compartilhada, não a renda do titular
- **GIVEN** a verba "Casa" do titular está compartilhada com a participante e o titular tem a renda extra "13º salário"
- **WHEN** a participante consulta a linha do tempo do período
- **THEN** a lista contém os gastos de "Casa" e não contém "13º salário"

#### Scenario: Terceiro não vê nada alheio
- **GIVEN** gastos e rendas de outro titular sem compartilhamento com o terceiro
- **WHEN** o terceiro consulta a linha do tempo
- **THEN** a API responde 200 com `items` vazio e `nextCursor` nulo

#### Scenario: Sem sessão
- **WHEN** um cliente sem sessão consulta a linha do tempo
- **THEN** a API responde 401
