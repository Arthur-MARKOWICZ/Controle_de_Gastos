# ledger/subscriptions Specification

## Purpose
Mostra as assinaturas da pessoa e quanto custam por mês, sugere recorrências a partir de cobranças repetidas no histórico e registra reajustes.

## Requirements

### Requirement: Lista de assinaturas
A API SHALL listar, para a pessoa autenticada, as recorrências `EXPENSE` não excluídas das verbas não arquivadas de que é proprietária, com verba, descrição, valor, dia, situação (ativa ou pausada) e próximo vencimento, e o total mensal das ativas como string decimal.

#### Scenario: Total soma só as despesas ativas
- **GIVEN** recorrências de despesa ativas de "39.90" e "21.90", uma pausada de "50.00" e um aporte de "500.00"
- **WHEN** a pessoa consulta as assinaturas
- **THEN** o total mensal é "61.80"
- **AND** a pausada aparece marcada e o aporte não aparece

#### Scenario: Participante e terceiro
- **GIVEN** a pessoa B participa da verba de A, que tem uma assinatura
- **WHEN** B, ou uma pessoa sem relação com a verba, consulta as assinaturas
- **THEN** a assinatura de A não aparece

#### Scenario: Sem sessão
- **WHEN** a consulta é feita sem sessão
- **THEN** a API responde 401

### Requirement: Detecção de cobranças repetidas
A API SHALL sugerir assinatura quando gastos do próprio dono, na mesma verba própria e com a mesma descrição (ignorando caixa, acentos e espaços repetidos), aparecerem exatamente uma vez em cada um de pelo menos 3 meses seguidos, o último no mês atual ou no anterior, com no máximo 5 dias de distância entre quaisquer dias do grupo (contando a virada do mês como um ciclo de 31 dias) e valores consecutivos variando no máximo 20%. Só os últimos 6 meses contam.

#### Scenario: Três meses seguidos geram sugestão
- **GIVEN** gastos "Netflix" de "39.90" em 10/10, 11/11 e 10/12
- **WHEN** a pessoa consulta as sugestões em 2026-12-22
- **THEN** há uma sugestão "Netflix" de "39.90" no dia 10

#### Scenario: Virada do mês
- **GIVEN** gastos "Netflix" de "39.90" em 30/10, 30/11 e 02/12
- **WHEN** a pessoa consulta as sugestões em 2026-12-22
- **THEN** há uma sugestão "Netflix" no dia 2

#### Scenario: Compra frequente não é assinatura
- **GIVEN** três gastos "Mercado" em cada um dos últimos três meses
- **WHEN** a pessoa consulta as sugestões
- **THEN** "Mercado" não é sugerido

#### Scenario: Critérios não atendidos
- **GIVEN** um histórico com só dois meses, ou com um mês pulado, ou com dias 2 e 20, ou com valores "30.00" e "90.00", ou sem descrição
- **WHEN** a pessoa consulta as sugestões
- **THEN** não há sugestão

#### Scenario: Já cadastrada
- **GIVEN** uma recorrência não excluída com a mesma descrição na mesma verba
- **WHEN** a pessoa consulta as sugestões
- **THEN** essa cobrança não é sugerida

#### Scenario: Gasto excluído ou de participante
- **GIVEN** um dos três gastos foi excluído, ou foram lançados por um participante
- **WHEN** a dona consulta as sugestões
- **THEN** não há sugestão

### Requirement: Aceitar uma sugestão
O dono SHALL poder aceitar uma sugestão, ajustando valor e dia, criando uma recorrência `EXPENSE` cujo primeiro mês é posterior ao último gasto que originou a sugestão.

#### Scenario: Sem cobrança duplicada no mês
- **GIVEN** uma sugestão cujo último gasto é de 2026-12
- **WHEN** o dono a aceita
- **THEN** a recorrência passa a gerar pendências a partir de 2027-01

#### Scenario: Não proprietário
- **WHEN** um participante, ou um terceiro, tenta aceitar uma sugestão da verba
- **THEN** a API responde 403 ao participante e 404 ao terceiro

### Requirement: Ignorar uma sugestão
O dono SHALL poder ignorar uma sugestão; a mesma descrição na mesma verba MUST NOT voltar a ser sugerida. Ignorar de novo SHALL ter o mesmo resultado.

#### Scenario: Ignorada não volta
- **GIVEN** a sugestão "Academia" foi ignorada
- **WHEN** um novo gasto "academia" é lançado no mês seguinte
- **THEN** ela não é sugerida

#### Scenario: Terceiro tenta ignorar
- **WHEN** uma pessoa sem relação com a verba tenta ignorar uma sugestão dela
- **THEN** a API responde 404

### Requirement: Reajuste de assinatura
A lista SHALL indicar reajuste quando o último valor confirmado de uma assinatura for maior que o confirmado antes dele (ou, na primeira confirmação, que o valor sugerido), mostrando o valor anterior e o novo.

#### Scenario: Valor subiu
- **GIVEN** a confirmação anterior foi "39.90"
- **WHEN** o dono confirma "44.90"
- **THEN** a assinatura mostra reajuste de "39.90" para "44.90"

#### Scenario: Valor igual ou menor
- **WHEN** o dono confirma "39.90" ou "29.90" depois de "39.90"
- **THEN** não há reajuste

### Requirement: Acesso premium preparado
Os recursos de assinaturas e calendário SHALL passar por uma única verificação de acesso premium, que hoje libera todas as contas. Quando ela negar, a API SHALL responder 403 com código `PREMIUM_REQUIRED` e nenhum alerta de reajuste ou vencimento SHALL ser criado. Recorrências existentes MUST NOT ser restringidas.

#### Scenario: Liberado hoje
- **WHEN** qualquer conta autenticada consulta as assinaturas
- **THEN** a API responde 200

#### Scenario: Verificação negando
- **GIVEN** a verificação premium nega a conta
- **WHEN** ela consulta as assinaturas
- **THEN** a API responde 403 com `PREMIUM_REQUIRED`
- **AND** criar e confirmar recorrências continua funcionando
