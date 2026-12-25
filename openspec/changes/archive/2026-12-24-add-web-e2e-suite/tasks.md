# Tasks

## 0. Verificação de e-mail

- [x] 0.1 Confirmar que `main` não tem mais versões Flyway duplicadas; verificar que o backend sobe em banco vazio
- [x] 0.2 Escrever o ADR-0055 (verificação de e-mail); verificar que cobre sessão no confirm, prazo e contas existentes
- [x] 0.3 TDD: tabela de tokens, emissão no cadastro, reenvio com limite, confirmação (dono, sem sessão 401, outra conta, expirado, usado, substituído, falha de envio); verificar com os testes de integração
- [x] 0.4 TDD: login social grava a verificação só com e-mail confirmado (Google `email_verified`) e migração marca contas sociais existentes; verificar com testes
- [x] 0.5 TDD: exclusão de conta e retenção cobrem os tokens; verificar com testes
- [x] 0.6 Regenerar `docs/api/openapi.yaml` e os tipos do MCP; verificar com `make api-contract-check` e `make mcp-api-types-check`
- [x] 0.7 TDD: rota `/verificar-email` e aviso com reenvio na tela de segurança; verificar com `make web-check`
- [x] 0.8 Atualizar `.env.example`, README e `docs/privacy/` para o novo token e e-mail; verificar que os nomes citados existem

## 1. Infraestrutura da suíte

- [x] 1.1 Adicionar `@playwright/test` a `web/`, criar `web/e2e/playwright.config.ts` (projetos `desktop` e `mobile`, `workers: 1`, trace/screenshot/relatório) e excluir `e2e/**` do Vitest; verificar que `make web-check` e `make backend-check` passa
- [x] 1.2 Criar o alvo `make e2e` (rede `monitoring`, compose isolado com `--env-file /dev/null`, espera de saúde, execução, `down -v` mesmo em falha) e documentar no README; verificar que sobe e derruba a stack sem tocar no volume de desenvolvimento
- [x] 1.3 Criar o auxiliar de teste (e-mail único, cadastro pela UI, limpeza de `auth_attempt`, verificação de e-mail por SQL); verificar com os testes do grupo 2

## 2. Jornadas

- [x] 2.1 Cadastro, saída, login e senha errada; verificar verde nos dois projetos
- [x] 2.2 Renda, verba de limite e gasto, afirmando saldo "900.00" (formatado em BRL) e ritmo; verificar verde nos dois projetos
- [x] 2.3 Compartilhamento entre duas contas, gasto do participante, acerto e ausência da verba para terceiro; verificar verde nos dois projetos
- [x] 2.4 Exclusão de conta e login recusado depois; verificar verde nos dois projetos
- [x] 2.5 Provar que a suíte detecta regressão: quebrar temporariamente uma asserção de saldo, conferir falha com trace e screenshot, e reverter

## 3. CI e documentação

- [x] 3.1 Adicionar o job `e2e` a `pull-request.yml` (actions por SHA, navegador Chromium, artefatos e logs em falha) e incluí-lo em `needs` de `pr-validado`; verificar com `pnpm exec lefthook validate`, `make deploy-check` e revisão do YAML
- [x] 3.2 Acrescentar a seção E2E ao ADR-0030 e atualizar a linha de testes em `docs/product/production-readiness.md`; verificar que os links e comandos citados existem

## 5. Verificação final

- [x] 5.1 Rodar `make e2e` três vezes seguidas, todas verdes, `make backend-check` e `make web-check`
