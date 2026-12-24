# email-verification Specification

## Purpose

Define como uma conta comprova a posse do seu e-mail, condição para receber convites de verbas compartilhadas.

## Requirements

### Requirement: Confirmation message on password registration
O sistema SHALL enviar ao e-mail cadastrado um link de confirmação quando uma conta nova é criada com senha. A resposta do cadastro MUST NOT revelar se o e-mail já existia, e uma falha de envio MUST NOT desfazer o cadastro.

#### Scenario: Conta nova
- **WHEN** um visitante se cadastra com e-mail ainda não usado
- **THEN** um link de confirmação é enviado a esse e-mail

#### Scenario: E-mail já cadastrado
- **WHEN** o cadastro usa um e-mail existente
- **THEN** a resposta é igual à de uma conta nova
- **AND** nenhum link é enviado

#### Scenario: Falha de envio
- **WHEN** o envio falha
- **THEN** a conta permanece criada e pode pedir reenvio

### Requirement: Confirmation requires the account session
A confirmação SHALL exigir o token do link e uma sessão autenticada da mesma conta. O token MUST ser de uso único, expirar em 24 horas e perder a validade quando outro é emitido.

#### Scenario: Confirmação pelo titular
- **WHEN** o titular autenticado confirma com um token válido
- **THEN** o e-mail passa a verificado e a conta pode ser convidada

#### Scenario: Outra conta ou sem sessão
- **WHEN** a confirmação vem sem sessão ou com a sessão de outra conta
- **THEN** ela é recusada e o e-mail continua não verificado

#### Scenario: Token inválido
- **WHEN** o token está expirado, usado ou substituído
- **THEN** a confirmação é recusada com um erro que permite pedir um novo link

### Requirement: Resend on request
Uma conta autenticada e não verificada SHALL poder pedir um novo link. Os pedidos MUST ser limitados por conta e por origem.

#### Scenario: Conta anterior à mudança
- **WHEN** uma conta não verificada pede o link
- **THEN** recebe um link válido no próprio e-mail

#### Scenario: Excesso de pedidos
- **WHEN** o limite é ultrapassado
- **THEN** nenhum outro e-mail é enviado

### Requirement: Login does not require confirmation
O sistema SHALL permitir o login de contas não verificadas.

#### Scenario: Login antes de confirmar
- **WHEN** uma conta não verificada informa credenciais corretas
- **THEN** o login é concluído

### Requirement: Provider-confirmed email is verified
Uma conta criada por login social SHALL nascer verificada quando o provedor confirma o e-mail, e MUST NOT ser marcada caso contrário. Contas já criadas por login social com o mesmo e-mail do provedor SHALL passar a verificadas.

#### Scenario: Provedor confirma
- **WHEN** uma conta nova é criada com um e-mail confirmado pelo provedor
- **THEN** ela pode ser convidada sem outro passo

#### Scenario: Provedor não confirma
- **WHEN** o provedor informa o e-mail como não confirmado
- **THEN** a conta é criada como não verificada
