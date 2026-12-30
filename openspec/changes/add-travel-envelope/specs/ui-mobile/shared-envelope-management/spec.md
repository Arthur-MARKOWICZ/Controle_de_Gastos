# Spec Delta

## ADDED Requirements

### Requirement: Travel sharing hides income options
Em viagem, o cliente SHALL mostrar a divisão como "partes iguais" e MUST NOT oferecer divisão proporcional, consentimento de renda nem divisão do aporte mensal. O acerto SHALL abrir com a viagem inteira. Ao encerrar uma viagem compartilhada, a confirmação MUST avisar que o acerto deixa de estar disponível.

#### Scenario: Regras de uma viagem
- **WHEN** o proprietário abre as regras de uma viagem compartilhada
- **THEN** vê "partes iguais" e o limite de aprovação na moeda da viagem, sem opção proporcional

#### Scenario: Acerto da viagem inteira
- **GIVEN** uma viagem com gastos em janeiro e fevereiro
- **WHEN** um membro abre o acerto
- **THEN** os saldos consideram os dois meses

#### Scenario: Encerrar com acerto em aberto
- **GIVEN** uma viagem compartilhada
- **WHEN** o proprietário pede para encerrar
- **THEN** a confirmação avisa para conferir o acerto antes

## MODIFIED Requirements

### Requirement: Split, settlement and approvals are shown from the API
O cliente SHALL exibir percentual e partes da divisão, saldos e transferências do acerto (com ação de registrar recebimento para o credor) e a fila de aprovações (aprovar/rejeitar só para o proprietário), tratando `409 INCOME_CONSENT_MISSING` com a lista de quem precisa consentir. Valores SHALL ser formatados na moeda informada pela API (BRL nas verbas comuns) a partir de strings decimais, sem aritmética de ponto flutuante.

#### Scenario: Acerto exibido
- **GIVEN** B deve `"100.00"` a A
- **WHEN** A abre o acerto do período
- **THEN** vê "B deve R$ 100,00 a A" e a ação de registrar recebimento

#### Scenario: Consentimento faltando
- **WHEN** a API responde `409 INCOME_CONSENT_MISSING`
- **THEN** o cliente mostra quem falta consentir, sem valores de renda

#### Scenario: Dependente
- **GIVEN** C é `DEPENDENT`
- **WHEN** C abre a verba
- **THEN** vê só os próprios lançamentos, seus pendentes e o formulário de gasto

#### Scenario: Acerto em outra moeda
- **GIVEN** uma viagem em EUR em que B deve `"50.00"` a A
- **WHEN** A abre o acerto
- **THEN** vê "B deve € 50,00 a A" e a ação de registrar recebimento
