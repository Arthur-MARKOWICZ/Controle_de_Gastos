# envelopes/business-context Specification

## Purpose
Separa verbas pessoais e do negócio na mesma conta e define como cada uma entra nos totais e no teto de renda.

## Requirements

### Requirement: Personal budget flag per envelope
Toda leitura de verba SHALL informar `countsInPersonalBudget`, calculado pelo modo do **proprietário**: falso somente para verba `BUSINESS` de proprietário em `SEPARATE`. Os clientes MUST usar esse campo, e não o perfil de quem olha, nos totais que somarem por conta própria.

#### Scenario: Participant without a profile
- **GIVEN** verba `BUSINESS` de proprietário em `SEPARATE` compartilhada com um participante sem perfil
- **WHEN** o participante lê a verba
- **THEN** `countsInPersonalBudget` é falso e a verba fica fora dos totais somados na tela

### Requirement: Change the context of an existing envelope
O proprietário com perfil SHALL poder trocar o contexto de uma verba existente. A troca para `PERSONAL` sem renda disponível MUST ser recusada sem mudar nada.

#### Scenario: Free the profile for deactivation
- **GIVEN** uma verba `BUSINESS` ativa
- **WHEN** o proprietário troca o contexto para `PERSONAL` e desativa o perfil
- **THEN** as duas operações têm sucesso

### Requirement: Envelope context
Toda verba SHALL ter contexto `PERSONAL` (padrão) ou `BUSINESS`, retornado em toda leitura da verba. Só o proprietário com perfil de negócio MUST poder definir `BUSINESS` ou trocar o contexto. "Sem categoria" é sempre `PERSONAL`. Gastos herdam o contexto atual da verba.

#### Scenario: Old client
- **WHEN** um cliente cria uma verba sem informar contexto
- **THEN** a verba é `PERSONAL`

#### Scenario: No profile
- **WHEN** um usuário sem perfil cria verba `BUSINESS`
- **THEN** a API responde 409

#### Scenario: Participant and third party
- **WHEN** um participante tenta trocar o contexto
- **THEN** a API responde 403
- **WHEN** um terceiro tenta trocar o contexto
- **THEN** a API responde 404

### Requirement: Separate mode excludes business from personal totals
Com o proprietário em `SEPARATE`, verbas `BUSINESS` MUST NOT consumir a renda pessoal nem ter teto de renda, e MUST NOT entrar no reservado, no não alocado e nos totais do resumo pessoal. Seus saldos e limites por verba seguem as regras atuais.

#### Scenario: Above income
- **GIVEN** renda "3000.00" e verbas pessoais "3000.00" em `SEPARATE`
- **WHEN** o titular cria verba `BUSINESS` de "2000.00"
- **THEN** a criação é aceita e o não alocado pessoal continua "0.00"

#### Scenario: Back to personal
- **GIVEN** o cenário acima
- **WHEN** o titular troca a verba para `PERSONAL`
- **THEN** a API recusa por falta de renda disponível

### Requirement: Combined mode keeps current rules
Em `COMBINED`, verbas `BUSINESS` SHALL entrar no teto, nos totais e na projeção como qualquer verba. Receitas do negócio MUST NOT somar à renda pessoal.

#### Scenario: Combined ceiling
- **GIVEN** renda "3000.00" e verbas pessoais "3000.00" em `COMBINED`
- **WHEN** o titular cria verba `BUSINESS` de "1.00"
- **THEN** a criação é recusada
