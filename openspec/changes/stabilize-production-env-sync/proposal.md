# Proposal

## Why

O workflow "Sincronizar env de produção" nunca teve uma execução com sucesso
(runs 51331607300, 51332507624 e 51596530168, issue #182): as três falharam com
`ssh: connect … Connection timed out` nas 4 tentativas, antes de gravar qualquer
coisa. Enquanto isso, rotação de segredos não chega à VPS e o `runtime.env` pode
divergir dos GitHub Secrets.

Causa provável: o secret `DEPLOY_PORT` foi alterado em 2026-12-21 14:28:24 UTC,
9 segundos depois de a porta 2222 entrar no firewall da VPS. Depois disso,
nenhuma conexão SSH do CI funcionou (5 deploys e 3 sincronizações). Em
2026-12-25, a porta 22 respondia com o banner do OpenSSH e a 2222 dava timeout.
O valor do secret é mascarado, então isto é inferência até a correção ser
verificada. A perda intermitente na porta 22, anterior à troca, é o que motivou
o ADR-0041.

O deploy em si já está estável: desde o PR #167 é por pull do GHCR, sem SSH.

## What Changes

- Correção operacional (usuário): voltar `DEPLOY_PORT` para `22` e remover a
  regra 2222 do firewall se nada a usar.
- `sincronizar-env.sh`: a mensagem final de falha de conexão passa a dizer o que
  conferir (porta, host, firewall), já que o log mascara os valores.
- Checklist de verificação pós-deploy em `docs/deploy/verificacao-pos-deploy.md`.
- `docs/deploy/https-producao.md`: `DEPLOY_PORT` é a porta em que o `sshd` escuta,
  e como diagnosticar timeout.

## Capabilities

### New Capabilities
- `quality/production-operations`: diagnóstico de falha na sincronização do env e
  verificação pós-deploy.

### Modified Capabilities
Nenhuma. A capacidade `deploy-env-producao` ainda está só na change
`deploy-por-pull-ghcr` (não arquivada) e os requisitos dela não mudam.

## Impact

- **Arquivos:** `infra/deploy/sincronizar-env.sh`, `infra/deploy/test.sh`,
  `docs/deploy/`.
- **Fora do repositório:** secret `DEPLOY_PORT`, firewall da Hostinger e execução
  dos workflows.
- **ADRs:** ADR-0041 (SSH só no `sincronizar-env`) e ADR-0012 seguem sem mudança.
- **Fora do escopo:** backend, web, mobile, desktop e MCP; o puxador (`vps-infra`);
  arquivar `deploy-por-pull-ghcr`; trocar o SSH da sincronização por outro
  mecanismo ou usar runner self-hosted.
