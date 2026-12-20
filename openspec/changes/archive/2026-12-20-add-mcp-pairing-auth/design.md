## Context

Ver proposal.md - Why. Estado atual: `AuthSession` tem `userId`, hash do refresh, expirações ocioso e absoluto, `revokedAt` e `revocationReason`, sem tipo de cliente. Os prazos (access 15 min, refresh ocioso 30 dias, absoluto 365 dias) vêm de `app.auth.*` e valem para todos. O refresh rotaciona a cada uso. O login social do mobile já usa um código de uso único (`OAuthMobileHandoff`: hash do código, `expiresAt`, `consumedAt`). O MCP (ADR-023) guarda access e refresh em arquivo `0600` e renova em `401`.

## Goals / Non-Goals

**Goals:**
- Autorizar o MCP por tela web, sem senha no terminal nem no contexto do agente, inclusive para quem só tem login social.
- Reduzir pedidos de novo login do MCP com prazos próprios e renovação tolerante a falhas.
- Permitir listar e revogar agentes.

**Non-Goals:**
- Escopos granulares de permissão; o limite continua sendo o conjunto de tools do ADR-023.
- Android e desktop; publicação do MCP como pacote.

## Decisions

1. **Pareamento estilo device flow, dois segredos.** O `userCode` curto é o que o humano confere; o `deviceSecret` fica só com o MCP e é o único que resgata a sessão. Quem vê o código na tela não rouba a sessão. Alternativa descartada: token de acesso pessoal colado no `mcp.json`, por deixar um segredo longo em texto e exigir gestão própria de revogação.
2. **Molde do handoff mobile.** Nova entidade `agent_pairing` (hashes, `expiresAt`, `approvedAt`, `approvedBy`, `consumedAt`, rótulo, último polling), no módulo `identity`, sem módulo novo. Códigos curtos usam alfabeto sem caracteres ambíguos; entropia compensada por 10 min de vida e limite de tentativas.
3. **Tipo de cliente na sessão.** Coluna `client_kind` (`WEB`, `MOBILE`, `MCP`, padrão `WEB` na migration) e `client_label` em `auth_session`. É o que permite listar, revogar e aplicar prazos por tipo. Alternativa descartada: tabela separada de sessões de agente, que duplicaria a rotação e a validação.
4. **Prazos por tipo, não access longo.** `app.auth.mcp.access-token-lifetime=1h`, `refresh-idle-lifetime=90d`; absoluto igual ao atual. O refresh renova o access em silêncio, então um access de dias quase não reduziria logins e ampliaria a exposição do arquivo local. O ganho vem do refresh ocioso maior.
5. **Renovação robusta no MCP.** Limpar a sessão só em `400` ou `401` definitivos; erro de rede e `5xx` preservam. Entre processos, serializar a renovação com lock no arquivo de sessão e reler o arquivo antes de renovar (outro processo pode já ter rotacionado). Evita corrida na rotação sem alterar o backend.
6. **Revogação com motivo próprio** (`AGENT_REVOKED`). O `SessionValidationFilter` consulta `sessions.isActive` em toda requisição autenticada, então a revogação vale na próxima chamada e o access de 1 h é seguro.
7. **Anti-phishing.** A aprovação, a consulta e a recusa exigem sessão que não seja `MCP` (uma sessão de agente roubada não cria novas sessões), mostra rótulo e horário do pedido e avisa para só aprovar códigos próprios. Limite de tentativas por titular e IP, reaproveitando `AuthAttemptService`. Mensagem única para código inválido, expirado ou usado.
8. **Tela de aprovação em destaque (opção C do mockup).** O terminal imprime um link `/conta/agentes?codigo=ABCD-1234`; a página abre direto na confirmação, com guia e lista recolhidos. Para mostrar rótulo e horário antes de aprovar, a API ganha `GET /auth/agent/pairings/{userCode}` e `POST .../deny`. O código na URL é aceitável por ser de uso único e valer 10 min; o login preserva o parâmetro no retorno. Mockup: `mockups/telas-agentes.html`.
9. **Canais.** API, web e MCP mudam; Android e desktop ficam fora. ADR novo revisa o ADR-023 (proibição de OAuth social no MCP) e nota de superação parcial no ADR-023.

## Risks / Trade-offs

- [Phishing do código: atacante induz a vítima a aprovar o dele] → rótulo e horário na tela, aviso explícito, código curto e expiração de 10 min.
- [Sessão MCP longa vazada do arquivo] → modo `0600`, revogação por tela, rotação do refresh, access de 1 h.
- [Pareamento sem sessão cria linhas por IP anônimo] → limite de criação por IP e limpeza das expiradas no job de retenção existente.
- [Lock de arquivo falha em sistemas de arquivos de rede] → degradar para releitura antes de renovar e tratar refresh rejeitado após releitura como definitivo.

## Migration Plan

1. Migration: coluna `client_kind` com padrão `WEB`, `client_label` nula, tabela `agent_pairing`. Sessões existentes seguem `WEB`.
2. Subir backend; depois web; depois MCP (o MCP antigo continua funcionando por senha).
3. Rollback: reverter o deploy; as colunas novas são aditivas e ignoradas pelo código anterior.

## Open Questions

- O relato de login pedido "depois de uns dias" não bate com o padrão de 30 dias de refresh ocioso. O cliente atual apaga a sessão em qualquer resposta não-OK do refresh, inclusive `5xx` (decisão 5 corrige). Conferir também se o ambiente publicado sobrescreve `AUTH_REFRESH_IDLE_LIFETIME`; isso não muda as tasks.
