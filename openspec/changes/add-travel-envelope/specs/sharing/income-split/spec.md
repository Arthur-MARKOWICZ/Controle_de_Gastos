# Spec Delta

## ADDED Requirements

### Requirement: Travel is always split equally
Em verba `TRAVEL`, `splitMode` SHALL ser sempre `EQUAL`. Definir `INCOME_PROPORTIONAL` MUST responder `400` sem alterar as regras. A renda e os consentimentos de renda dos membros MUST NOT ser lidos nem exigidos em viagem. `approvalThreshold`, limites e mesadas SHALL ser interpretados na moeda da viagem.

#### Scenario: Divisão proporcional recusada
- **WHEN** o proprietário envia `splitMode=INCOME_PROPORTIONAL` em uma viagem
- **THEN** a API responde `400` e o modo continua `EQUAL`

#### Scenario: Sem renda nem consentimento
- **GIVEN** uma viagem com A e B `MEMBER`, ambos sem renda e sem consentimento
- **WHEN** A consulta o acerto
- **THEN** a API responde `200` com partes iguais

#### Scenario: Limite na moeda da viagem
- **GIVEN** uma viagem em `EUR` com `approvalThreshold` `"100.00"`
- **WHEN** um participante registra um gasto de `"150.00"` em `EUR`
- **THEN** o gasto fica pendente e a pendência informa `"150.00"` em `EUR`

#### Scenario: Participante tenta alterar
- **WHEN** um participante envia regras para a viagem
- **THEN** a API responde `403` e nada muda
