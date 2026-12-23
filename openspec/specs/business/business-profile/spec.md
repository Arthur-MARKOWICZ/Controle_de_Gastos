# business/business-profile Specification

## Purpose
Permite que MEIs e autônomos ativem um perfil de negócio na conta e decidam se o orçamento do negócio fica separado do pessoal.

## Requirements

### Requirement: Business profile per account
A API SHALL permitir que o usuário autenticado crie, consulte, altere e desative um único perfil de negócio do tipo `MEI` ou `AUTONOMOUS`. `MEI` MUST ter data de abertura não futura. O perfil é privado do titular.

#### Scenario: MEI profile
- **WHEN** o titular cria um perfil `MEI` com abertura "2027-03-15"
- **THEN** a API responde o perfil com orçamento `SEPARATE`

#### Scenario: MEI without opening date
- **WHEN** o titular cria um perfil `MEI` sem data de abertura
- **THEN** a API responde 400

#### Scenario: Others cannot see it
- **GIVEN** um participante de uma verba do titular e um terceiro
- **WHEN** cada um consulta o próprio perfil
- **THEN** nenhum recebe dados do perfil do titular

### Requirement: Separate or combined business budget
O titular SHALL escolher entre `SEPARATE` (padrão) e `COMBINED`, e MUST poder trocar depois. A troca para `COMBINED` MUST ser recusada, sem mudar nada, quando o total das verbas passar da renda do mês corrente.

#### Scenario: Combined does not fit the income
- **GIVEN** renda "3000.00", verbas pessoais "2500.00" e do negócio "1000.00" em `SEPARATE`
- **WHEN** o titular escolhe `COMBINED`
- **THEN** a API responde 409 e o modo continua `SEPARATE`

#### Scenario: Back to separate
- **GIVEN** modo `COMBINED`
- **WHEN** o titular escolhe `SEPARATE`
- **THEN** as verbas do negócio deixam de consumir a renda pessoal

### Requirement: Deactivate the profile
Desativar o perfil MUST ser recusado enquanto houver verba ativa do negócio. Receitas e pagamentos de DAS registrados SHALL ser mantidos para uma reativação.

#### Scenario: Active business envelope
- **WHEN** o titular desativa o perfil com uma verba do negócio ativa
- **THEN** a API responde 409

### Requirement: Premium check and titular rights
Os recursos de negócio SHALL passar pela verificação premium única da conta e responder 403 `PREMIUM_REQUIRED` quando negada. Perfil, receitas e pagamentos de DAS MUST entrar na exportação do titular e ser apagados com a conta.

#### Scenario: Account deletion
- **WHEN** o titular exclui a conta
- **THEN** perfil, receitas e pagamentos de DAS são apagados
