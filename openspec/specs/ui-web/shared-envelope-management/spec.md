# shared-envelope-management Specification

## Purpose

Apresenta no cliente Web (Next.js) os fluxos de regras de compartilhamento, consentimento de renda, divisão, acerto de contas, aprovação de gastos e perfis, sem reimplementar regra de negócio.

## Requirements

### Requirement: Owner manages sharing rules and profiles
O proprietário SHALL configurar modo de divisão, limite de aprovação e perfil (com limite e mesada) de cada participante a partir da verba compartilhada; o participante MUST NOT ver esses controles. Erros da API SHALL aparecer com a mensagem retornada.

#### Scenario: Dono configura
- **GIVEN** o proprietário na verba compartilhada
- **WHEN** ele altera o modo para proporcional e define um limite de aprovação
- **THEN** o cliente envia as regras e mostra os valores confirmados

#### Scenario: Participante não vê gestão
- **GIVEN** B é participante
- **WHEN** B abre a verba
- **THEN** não há controles de regras, perfil nem aprovação

### Requirement: Income consent is explicit and reversible
O cliente SHALL pedir o consentimento de uso e, separadamente, o de exibição da renda, com texto que explica a inferência possível, ambos desligados por padrão e revogáveis a qualquer momento.

#### Scenario: Consentimento separado
- **WHEN** B abre o consentimento de renda
- **THEN** vê duas opções independentes, desligadas, e só a de exibição depende da de uso

#### Scenario: Consentimento salvo ao reabrir
- **GIVEN** B já consentiu o uso e a exibição da renda
- **WHEN** B reabre o consentimento de renda (ou o proprietário reabre o próprio)
- **THEN** as opções aparecem marcadas conforme o estado salvo, lido da API

### Requirement: Split, settlement and approvals are shown from the API
O cliente SHALL exibir percentual e partes da divisão, saldos e transferências do acerto (com ação de registrar recebimento para o credor) e a fila de aprovações (aprovar/rejeitar só para o proprietário), tratando `409 INCOME_CONSENT_MISSING` com a lista de quem precisa consentir. Valores SHALL ser formatados em BRL a partir de strings decimais, sem aritmética de ponto flutuante.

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

### Requirement: Shared envelope surfaces owner-facing state
O drawer de participantes SHALL mostrar o perfil ("Membro"/"Dependente") ao lado do e-mail de cada participante. O botão "Regras, divisão e acerto" SHALL alternar a seção com `aria-expanded`, rolando e focando o título da seção ao abrir. O card da verba do proprietário SHALL mostrar o selo "Compartilhada" quando houver participantes e, havendo gastos pendentes (`pendingApprovalCount`), um contador "N aguardando aprovação" que abre as aprovações.

#### Scenario: Perfil na lista
- **GIVEN** B é `MEMBER` e C é `DEPENDENT`
- **WHEN** o proprietário abre os participantes
- **THEN** cada linha mostra o perfil ao lado do e-mail

#### Scenario: Seção de regras abre à vista
- **WHEN** o proprietário aciona "Regras, divisão e acerto"
- **THEN** o botão fica `aria-expanded="true"`, a seção rola para a vista e o foco vai ao seu título
- **WHEN** aciona de novo
- **THEN** a seção fecha e `aria-expanded="false"`

#### Scenario: Card do proprietário
- **GIVEN** a verba tem participantes e 2 gastos pendentes
- **WHEN** o proprietário vê o card
- **THEN** há o selo "Compartilhada" e "2 aguardando aprovação", que abre a fila de aprovações
