# Tasks

## 1. Encoder Argon2id (TDD)

- [x] 1.1 Escrever testes unitários do `PasswordEncoder` (encode Argon2id com `m=19456,t=2,p=1`, matches Argon2id, matches BCrypt `$2a$`/`$2b$`/`$2y$`, `upgradeEncoding` verdadeiro/falso, nulos e hashes malformados) e verificar que falham antes da implementação
- [x] 1.2 Implementar o encoder composto e `AuthConfiguration.passwordEncoder()` com os parâmetros do ADR-0005; verificar que os testes do 1.1 passam

## 2. Upgrade transparente e fluxos de senha (TDD)

- [x] 2.1 Escrever testes de `AuthenticationService` e de API para cadastro Argon2id, login com BCrypt legado que regrava Argon2id, login seguinte sem rehash, upgrade no login com MFA e falha de login sem rehash; verificar a falha inicial
- [x] 2.2 Implementar o upgrade no login com `UPDATE` condicional no repositório, sem mutar a entidade gerenciada; verificar que os testes do 2.1 passam
- [x] 2.3 Cobrir redefinição/definição de senha gravando Argon2id e `matches` de MFA, encerramento de conta e login methods com BCrypt legado e Argon2id; verificar os testes verdes

## 3. Governança

- [x] 3.1 Atualizar ADR-0005 e `docs/privacy/requisitos-de-seguranca.md` com os parâmetros efetivos e a migração transparente
- [x] 3.2 Atualizar a spec vigente `openspec/specs/identity/password-hash/spec.md`

## 4. Verificação

- [x] 4.1 Rodar `cd backend && ./gradlew check` (JaCoCo ADR-0030 e Modulith) e registrar o resultado

## 5. Correção de review: CAS no upgrade

- [x] 5.1 Trocar `replacePasswordHash` + `save` por `UPDATE` condicional; cobrir zero linhas quando o hash mudou ou a conta não está `ACTIVE`
- [x] 5.2 Restringir Argon2id a `v=19` e completar os testes pedidos no review
