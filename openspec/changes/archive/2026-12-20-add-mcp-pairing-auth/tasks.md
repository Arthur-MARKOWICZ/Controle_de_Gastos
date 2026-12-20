# Tasks

## 1. Backend: sessão com tipo de cliente e prazos do MCP

- [x] 1.1 Migration `V31` com `client_kind` (padrão `WEB`) e `client_label` em `auth_session` e tabela `agent_pairing` (hashes, expiração, aprovação, consumo, rótulo, último polling). Verificação: teste de migration em Testcontainers confirma sessões existentes como `WEB`.
- [x] 1.2 Propriedades `app.auth.mcp.access-token-lifetime` (1h) e `refresh-idle-lifetime` (90d) em `application.yml` e `compose.yaml`; `SessionService` escolhe os prazos pelo tipo de cliente. Verificação: teste unitário com sessão `MCP` (3600 s, 90 d) e `WEB` (900 s, 30 d) inalteradas.
- [x] 1.3 Revisar a validação do refresh para manter o prazo do tipo de cliente na rotação. Verificação: teste em que a sessão `MCP` rotacionada preserva o prazo de 90 dias.

## 2. Backend: pareamento

- [x] 2.1 TDD: `POST /auth/agent/pairings` cria pareamento (código `ABCD-1234`, segredo, 10 min, intervalo), grava só hashes, valida rótulo, limita criação por IP. Verificação: teste de integração cobre `201`, `400` e `429`.
- [x] 2.2 TDD: `POST /auth/agent/pairings/approve` com sessão obrigatória, mensagem única para código inválido, expirado ou usado, e limite de tentativas por titular e IP via `AuthAttemptService`. Verificação: teste de integração cobre `204`, `401`, `400` idêntico nos três casos e `429`.
- [x] 2.3 TDD: `POST /auth/agent/pairings/token` devolve `AUTHORIZATION_PENDING`, `SLOW_DOWN` e, aprovado, emite sessão `MCP` do aprovador com rótulo, consumindo o pareamento; segundo resgate e expirado falham. Verificação: teste de integração cobre pendente, resgate, reuso e `PAIRING_EXPIRED`.
- [x] 2.4 Incluir pareamentos expirados na limpeza do `IdentityRetentionService`. Verificação: teste remove expirados e mantém os pendentes válidos.

- [x] 2.5 TDD: `GET /auth/agent/pairings/{userCode}` (rótulo, pedido, expiração, sem segredos) e `POST /auth/agent/pairings/deny`, com `404` uniforme e limite de tentativas compartilhado; o resgate do MCP após negar responde `ACCESS_DENIED`. Verificação: teste de integração cobre consulta, negação e os quatro casos de `404` idêntico.

## 3. Backend: listar e revogar agentes

- [x] 3.1 TDD: `GET /auth/agent/sessions` lista só sessões `MCP` ativas do titular, sem segredos. Verificação: teste de integração com sessões de A e B e uma `WEB` de A.
- [x] 3.2 TDD: `DELETE /auth/agent/sessions/{id}` revoga com motivo `AGENT_REVOKED`, `404` para terceiro. Verificação: teste confirma `204`, `401` no access revogado e `404` para B.
- [x] 3.3 Regenerar `docs/api/openapi.yaml` e os tipos gerados do web e do MCP. Verificação: `make` do contrato e a checagem de tipos passam sem diferença.

## 4. MCP

- [x] 4.1 TDD: corrigir `doRefresh` e `requestJson` para limpar a sessão só em `400`/`401` e preservar em erro de rede ou `5xx`, devolvendo erro temporário. Verificação: testes em `api-client.test.ts` para os três casos.
- [x] 4.2 TDD: lock no arquivo de sessão e releitura antes de renovar, para dois processos não se invalidarem. Verificação: teste simula duas renovações concorrentes e ambas seguem autenticadas.
- [x] 4.3 TDD: fluxo de pareamento no cliente e CLI `pnpm auth-pair` (mostra código e link com o código, faz polling no intervalo, salva `0600`, sem imprimir segredos). Verificação: testes com aprovado, recusado e expirado.
- [x] 4.4 Tool `login` sem credenciais inicia o pareamento e devolve só código e link; `AUTH_REQUIRED` orienta a parear; `auth-login` por senha segue funcionando. Verificação: `server.test.ts` cobre os três comportamentos e que nenhuma resposta contém token ou segredo.
- [x] 4.5 Atualizar `mcp/README.md` com o pareamento como caminho recomendado. Verificação: revisão do texto e `pnpm test` e `pnpm build` verdes.

## 5. Web

- [x] 5.1 TDD: rota `/conta/agentes` protegida que preserva o parâmetro `codigo` pelo login. Verificação: teste de redirecionamento sem sessão volta à mesma URL com o código.
- [x] 5.2 TDD: tela Autorizar agente (código, rótulo, tempo do pedido, pode e não pode, aviso, Autorizar e Recusar) aberta por link ou por campo digitado, com mensagem única para código inválido. Verificação: testes de componente para link, digitação, autorizar, recusar e inválido; conferência visual em `preview_start` contra a opção C do mockup.
- [x] 5.3 TDD: guia recolhido (Cursor, Claude Desktop, Claude Code) com snippet da URL da API e copiar, expandido só sem agentes e sem código. Verificação: testes dos dois estados e do botão de copiar.
- [x] 5.4 TDD: lista de agentes conectados recolhível com Revogar, confirmação e estado vazio; link a partir de `/conta/seguranca`. Verificação: testes de listar, revogar e vazio.

- [x] 5.5 TDD: cards "O que pedir ao agente" em `/conta/agentes` (lançar gasto, resumo do mês, criar verbas, e B3 como "em breve" sem botão) com Copiar pedido. Verificação: teste de componente cobre cards, cópia e o card da B3 sem botão.

## 6. Documentação e qualidade

- [x] 6.1 ADR `0040` revisando o ADR-023 (pareamento cobre quem não tem senha) e nota de superação parcial no ADR-023. Verificação: arquivos presentes e referenciados.
- [x] 6.2 Rodar as suítes de backend, web e MCP e `openspec validate add-mcp-pairing-auth`. Verificação: tudo verde.

## Workflow follow-up

- Quando o MCP ganhar tools de carteira (operações de ações), liberar o card da B3 em `/conta/agentes` e documentar o fluxo do extrato no `mcp/README.md`, citando o aviso de nunca compartilhar a senha da B3. Fica fora desta change; abrir uma change própria.
