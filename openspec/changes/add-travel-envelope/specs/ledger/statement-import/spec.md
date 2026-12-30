# Spec Delta

## ADDED Requirements

### Requirement: Extrato só entra em verba em BRL
Os valores do extrato são em BRL. A importação MUST NOT sugerir viagem em outra moeda e MUST recusar por inteiro a confirmação que use uma. Viagem própria em BRL SHALL ser aceita.

#### Scenario: Confirmar em viagem em euro
- **WHEN** a pessoa confirma linhas, e uma delas aponta para uma viagem em EUR
- **THEN** a API responde 400 com código `CURRENCY_MISMATCH` e nenhum gasto é criado

#### Scenario: Descrição usada em viagem em euro
- **GIVEN** a descrição "Restaurante" só foi usada em uma viagem em EUR
- **WHEN** a pessoa importa "Restaurante"
- **THEN** a sugestão é "Sem categoria"

#### Scenario: Gasto em euro com mesmo valor
- **GIVEN** um gasto manual de `"30.00"` em uma viagem em EUR na data da linha
- **WHEN** o extrato traz `"30.00"` nessa data
- **THEN** a linha não é marcada como possível duplicata

#### Scenario: Viagem em BRL
- **WHEN** a pessoa confirma uma linha em uma viagem própria em BRL
- **THEN** o gasto é criado nela
