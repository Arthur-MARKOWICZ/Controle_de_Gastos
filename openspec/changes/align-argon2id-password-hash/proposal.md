# Proposal

## Why

O ADR-0005 e `docs/privacy/requisitos-de-seguranca.md` exigem Argon2id, mas o
módulo `identity` ainda grava e verifica senhas com `BCryptPasswordEncoder(12)`.
A issue #181 pede alinhar código e documentação na opção A (Argon2id), com
upgrade transparente dos hashes BCrypt legados no login.

## What Changes

- Novas senhas passam a ser gravadas em Argon2id (`$argon2id$`) com salt de 16
  bytes, hash de 32 bytes, paralelismo 1, memória 19 MiB (`19456` KiB) e 2
  iterações.
- A verificação aceita hashes Argon2id e hashes BCrypt legados sem prefixo
  (`$2a$`, `$2b$`, `$2y$`) em todos os fluxos que chamam `matches`.
- Login bem-sucedido com hash legado (ou Argon2id fora dos parâmetros atuais)
  regrava o hash em Argon2id, inclusive quando o login segue para o desafio MFA.
- ADR-0005 e os requisitos de segurança registram a efetivação e a migração.

## Capabilities

### New Capabilities

- `identity/password-hash`: armazenamento Argon2id, verificação de hashes
  legados e upgrade transparente no login.

### Modified Capabilities

Nenhuma. As specs vigentes de `identity` (`home-note`, `mcp-pairing`,
`mfa-api`, `oauth-mobile-handoff`) não descrevem o algoritmo de hash.

## Impact

- Backend: `AuthConfiguration`, encoder de senha, `AuthenticationService`,
  `UserAccount` e testes do módulo `identity`.
- Documentação: ADR-0005 e `docs/privacy/requisitos-de-seguranca.md`.
- Sem migration Flyway: `user_account.password_hash` já é `VARCHAR(255)`.
- `org.bouncycastle:bcprov-jdk18on:1.84` já está no backend.
- Sem mudança de contrato HTTP, clientes, cache ou módulo novo.

## Fora do escopo

- Benchmark operacional de Argon2id na VPS.
- Alterar `docs/product/decision-log.md`.
- Rehash em lote fora do login.
- Troca de parâmetros além dos definidos no ADR-0005.
- Canais web, Android, desktop e MCP (consomem a API sem conhecer o hash).

## ADRs

- ADR-0005: exige Argon2id com os parâmetros acima; será atualizado para
  registrar a efetivação no código e a migração transparente.
- ADR-0008: a credencial continua no agregado `user_account`.
- ADR-0018 e ADR-0020: redefinição e definição de senha seguem a mesma
  política Argon2id.
- ADR-0030: testes e cobertura JaCoCo do backend.
