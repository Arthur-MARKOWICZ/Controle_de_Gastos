# Tasks

## 1. Diagnóstico na falha (TDD)

- [x] 1.1 Em `infra/deploy/test.sh`, no cenário de SSH sempre falhando, exigir que a saída cite `DEPLOY_PORT`, `DEPLOY_HOST` e firewall sem os valores; verificar que o teste falha
- [x] 1.2 Ajustar a mensagem final de `infra/deploy/sincronizar-env.sh` e verificar `bash infra/deploy/test.sh` verde

## 2. Documentação

- [ ] 2.1 Criar `docs/deploy/verificacao-pos-deploy.md` (workflow verde, Deployment `production` no commit da `main`, containers saudáveis, HTTPS público, sincronização e recriação após rotação de secret) e verificar que cada comando roda como escrito
- [x] 2.2 Em `docs/deploy/https-producao.md`, explicar `DEPLOY_PORT` e o diagnóstico de timeout e linkar o checklist; verificar os links

## 3. Correção em produção (ações do usuário)

- [x] 3.1 Alterar o secret `DEPLOY_PORT` para `22`; verificar com `gh secret list` a data atualizada
- [x] 3.2 Na VPS, copiar `/srv/controle-gastos/runtime.env` para uma cópia `0600` e verificar que ela existe
- [ ] 3.3 Rodar "Sincronizar env de produção" na `main` e verificar o run verde; comparar o arquivo novo com a cópia por hash das linhas, sem exibir valores, e apagar a cópia
- [x] 3.4 Recriar os containers com o env novo e verificar a saúde pelo checklist
- [x] 3.5 Verificar o deploy do último commit da `main` pelo checklist (workflow e Deployment com sucesso)
- [ ] 3.6 Remover a regra 2222 do firewall se nada a usar; verificar que o SSH na 22 segue respondendo
