# Design

## Context

Ver `proposal.md`. O `sincronizar-env.yml` é o único uso restante de SSH
(ADR-0041). O runtime.env atual da VPS existe (o puxador faz deploy com ele), mas
não foi escrito por este workflow, que nunca teve sucesso.

## Goals / Non-Goals

**Goals:** sincronização verde na `main`, falha autoexplicativa e verificação
pós-deploy repetível.

**Non-Goals:** mudar o mecanismo de deploy; automatizar o checklist.

## Decisions

- **Voltar para a porta 22** em vez de fazer o `sshd` escutar na 2222: a 22 já
  responde e o `DEPLOY_KNOWN_HOSTS` existente vale para ela (porta não padrão
  exigiria a entrada `[host]:porta`). Se a 2222 for intencional, a alternativa é
  configurar o `sshd` nela e regravar o `DEPLOY_KNOWN_HOSTS`.
- **Sem mais retries no script:** 4 tentativas com 3 conexões cada já esperam ~4
  min; nenhum retry resolve porta errada. A perda intermitente na 22 se resolve
  rodando o workflow de novo, aceitável para uma ação manual e rara.
- **Só a mensagem de erro muda no código.** O stderr do `ssh` já mostra a causa.

## Risks / Trade-offs

- A primeira sincronização bem-sucedida sobrescreve o `runtime.env` atual; um
  secret divergente (em especial `AUTH_TOTP_ENCRYPTION_KEY` ou
  `POSTGRES_PASSWORD`) quebraria MFA ou o acesso ao banco → copiar o arquivo na
  VPS antes, comparar por hash sem exibir valores e apagar a cópia depois.
- A causa é inferida → se a falha persistir na 22, investigar na VPS (`ss -lntp`,
  `journalctl -u ssh`, regras locais de firewall, fail2ban) antes de mexer no
  workflow.

## Migration Plan

Mesclar a mudança, corrigir o secret, fazer a cópia do `runtime.env`, rodar o
workflow, comparar e recriar os containers. Rollback: restaurar a cópia.
