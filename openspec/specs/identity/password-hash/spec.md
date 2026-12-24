# identity/password-hash Specification

## Purpose

Garante que o módulo `identity` armazene senhas em Argon2id com os parâmetros
do ADR-0005, verifique hashes BCrypt legados e migre o hash no login
bem-sucedido.

## Requirements

### Requirement: Encode new passwords with Argon2id
O sistema SHALL gravar senha nova somente como Argon2id (`$argon2id$`) com
salt de 16 bytes, hash de 32 bytes, paralelismo 1, memória `19456` KiB e 2
iterações. Cadastro, redefinição e definição de senha MUST usar essa
codificação. O hash MUST NOT conter a senha em claro.

#### Scenario: Cadastro gera Argon2id
- **GIVEN** um e-mail ainda não cadastrado
- **WHEN** a pessoa se cadastra com uma senha válida
- **THEN** `user_account.password_hash` começa com `$argon2id$`
- **AND** o hash contém `m=19456`, `t=2` e `p=1`

#### Scenario: Redefinição grava Argon2id
- **GIVEN** uma conta ativa com token de recuperação válido
- **WHEN** a pessoa conclui a redefinição com uma senha nova válida
- **THEN** o hash persistido é Argon2id com os parâmetros do ADR-0005

#### Scenario: Definição de senha em conta social grava Argon2id
- **GIVEN** uma conta autenticada sem senha
- **WHEN** o titular define uma senha válida
- **THEN** o hash persistido é Argon2id com os parâmetros do ADR-0005

### Requirement: Verify Argon2id and legacy BCrypt hashes
O sistema SHALL aceitar em `matches` tanto hashes Argon2id quanto hashes
BCrypt legados sem prefixo que comecem com `$2a$`, `$2b$` ou `$2y$`. Hash
nulo, vazio ou malformado MUST falhar a verificação sem autenticar. Login com
conta inexistente MUST continuar comparando contra um hash fictício e
responder de forma genérica.

#### Scenario: Login com BCrypt legado
- **GIVEN** uma conta ativa cujo hash começa com `$2a$`, `$2b$` ou `$2y$`
- **WHEN** a pessoa entra com a senha correta
- **THEN** a autenticação por senha é aceita

#### Scenario: MFA, encerramento e métodos de login aceitam os dois formatos
- **GIVEN** uma conta com hash BCrypt legado ou Argon2id
- **WHEN** o titular confirma a senha para iniciar MFA, encerrar a conta ou
  usar outro fluxo que verifica a senha atual
- **THEN** a senha correta é aceita e a senha errada é recusada

#### Scenario: Hash malformado não autentica
- **WHEN** a verificação recebe hash nulo, vazio ou malformado
- **THEN** `matches` devolve falso
- **AND** o login responde credenciais inválidas, sem revelar o motivo

### Requirement: Upgrade legacy hashes on successful password login
Quando o login por e-mail e senha for bem-sucedido e o hash atual precisar de
atualização, o sistema SHALL gravar um novo hash Argon2id na mesma operação,
sem impedir o login. A gravação MUST ser um `UPDATE` condicional que altere
somente `password_hash` e `updated_at` quando o hash anterior ainda for o
mesmo e a conta continuar `ACTIVE`. Se zero linhas forem afetadas, o sistema
MUST NOT sobrescrever o registro. Hash já em Argon2id com os parâmetros
atuais MUST NOT ser regravado. Login com senha incorreta MUST NOT alterar o
hash. Se o login exigir MFA, o upgrade MUST ocorrer depois da senha conferir
e antes do desafio.

#### Scenario: Login legado migra o hash
- **GIVEN** uma conta ativa com hash BCrypt legado
- **WHEN** a pessoa entra com a senha correta
- **THEN** o login conclui
- **AND** o hash persistido passa a ser Argon2id com os parâmetros atuais

#### Scenario: Login Argon2id não regrava o hash
- **GIVEN** uma conta cujo hash já é Argon2id com os parâmetros atuais
- **WHEN** a pessoa entra com a senha correta
- **THEN** o hash persistido permanece o mesmo

#### Scenario: Login com MFA migra o hash na etapa da senha
- **GIVEN** uma conta com MFA ativo e hash BCrypt legado
- **WHEN** a pessoa informa a senha correta
- **THEN** a API devolve o desafio MFA
- **AND** o hash persistido já está em Argon2id

#### Scenario: Senha errada não migra o hash
- **GIVEN** uma conta com hash BCrypt legado
- **WHEN** o login usa senha incorreta
- **THEN** a API responde credenciais inválidas
- **AND** o hash persistido continua BCrypt

#### Scenario: Upgrade condicional não sobrescreve hash já alterado
- **GIVEN** uma conta cujo `password_hash` mudou depois da leitura do login
- **WHEN** o upgrade condicional tenta gravar o hash Argon2id antigo
- **THEN** zero linhas são afetadas
- **AND** o hash persistido permanece o da alteração concorrente

#### Scenario: Upgrade condicional não reabre conta excluída
- **GIVEN** uma conta que deixou de estar `ACTIVE` durante o login
- **WHEN** o upgrade condicional executa
- **THEN** zero linhas são afetadas
- **AND** o status e o hash da exclusão permanecem
