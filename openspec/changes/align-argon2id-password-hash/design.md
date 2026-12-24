# Design

## Context

Ver `proposal.md`. Hoje `AuthConfiguration.passwordEncoder()` devolve
`BCryptPasswordEncoder(12)`. Os hashes persistidos começam com `$2a$`, `$2b$`
ou `$2y$`, sem prefixo `{bcrypt}`. `AuthenticationService` já compara senha
contra um hash fictício quando a conta não existe, para não vazar existência
pelo tempo.

## Goals / Non-Goals

**Goals:**

- Codificar senhas novas só em Argon2id com os parâmetros do ADR-0005.
- Verificar Argon2id e BCrypt legado em qualquer `matches`.
- Atualizar o hash no login bem-sucedido quando `upgradeEncoding` for verdadeiro.
- Manter respostas genéricas e a comparação fictícia no login.

**Non-Goals:**

- Benchmark na VPS, rehash em lote e alteração de `decision-log.md`.
- Prefixo `{bcrypt}` / `DelegatingPasswordEncoder` (os hashes atuais não o usam).

## Decisions

### 1. Encoder composto no módulo identity

- **Escolha:** um `PasswordEncoder` próprio que codifica com
  `Argon2PasswordEncoder(16, 32, 1, 19456, 2)` e, em `matches`, escolhe
  Argon2id ou `BCryptPasswordEncoder(12)` pelo prefixo do hash armazenado.
- **Por quê:** hashes legados não têm `{id}`; o delegating padrão do Spring
  não os reconheceria.
- **Alternativa rejeitada:** só Argon2id, quebrando login de contas existentes.

### 2. `upgradeEncoding`

- BCrypt `$2a$` / `$2b$` / `$2y$` → `true`.
- Argon2id nos parâmetros atuais → `false`.
- Argon2id fora dos parâmetros atuais → o resultado de
  `Argon2PasswordEncoder.upgradeEncoding`, quando suportado.
- Nulo, vazio ou malformado → `false`, sem lançar.

### 3. Upgrade no login, após a senha conferir

- **Escolha:** em `AuthenticationService`, depois de senha correta e conta
  `ACTIVE`, se `upgradeEncoding` for verdadeiro, gravar o novo hash Argon2id
  com `UPDATE` condicional no repositório: só `password_hash` e `updated_at`,
  com `WHERE id = :id AND password_hash = :previousHash AND status = 'ACTIVE'`.
  A entidade gerenciada não é mutada, para o dirty-checking não reescrever as
  demais colunas. `@Modifying(flushAutomatically = true, clearAutomatically = false)`
  evita interferir com `sessions.start(...)`. Zero linhas afetadas não
  sobrescreve o registro. O upgrade ocorre antes de emitir sessão ou desafio MFA.
- **Por quê:** a senha em claro só existe nesse ponto; o MFA não deve adiar a
  migração. O compare-and-swap impede lost update contra redefinição de senha
  ou exclusão LGPD concorrente.
- Login com falha, conta inexistente ou bloqueada não regrava o hash.
- `password_changed_at` permanece o da última troca real de senha.

### 4. Entradas inválidas

- `matches` com senha ou hash nulos/malformados devolve `false`, sem
  distinguir o motivo na API.
- O login continua usando o hash fictício (agora Argon2id) quando não há
  conta ou senha.

## Risks / Trade-offs

- [BCrypt e Argon2id têm custos diferentes] → o hash fictício cobre conta
  inexistente; após o primeiro login bem-sucedido o hash legado some.
- [Falha ao persistir o upgrade] → a transação do login reverte; o usuário
  tenta de novo com o hash antigo ainda válido.

## Migration Plan

1. Implantar o encoder composto.
2. Contas existentes autenticam com BCrypt e migram no próximo login válido.
3. Cadastro, redefinição e definição de senha já gravam Argon2id.

**Reversão:** voltar o bean para BCrypt impediria login das contas já
migradas; a reversão exigiria manter o encoder composto só para `matches`.

## Open Questions

Nenhuma. Os parâmetros e a opção A foram fechados na issue #181.
