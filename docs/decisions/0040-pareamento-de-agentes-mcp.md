# ADR-0040: Pareamento de agentes MCP por código e sessão própria do MCP

## Status

Aceito. Revisa parcialmente o [ADR-023](0023-mcp-cliente-rest-stdio.md).

## Data

2026-12-20

## Contexto

O [ADR-023](0023-mcp-cliente-rest-stdio.md) autentica o MCP por e-mail e senha
(`pnpm auth-login` ou a tool `login`) e proíbe OAuth social no servidor. Isso deixa
três problemas:

- quem entrou por Google ou GitHub não tem senha e não consegue conectar um agente;
- a tool `login` leva a senha ao contexto do agente, e o CLI exige clonar o repositório
  só para digitá-la;
- o MCP volta a pedir login: o cliente apaga a sessão em qualquer resposta não-OK do
  refresh (inclusive `5xx` e falha de rede), e dois processos que renovam o mesmo
  arquivo podem se invalidar pela rotação do refresh.

O login social mobile já usa um código de uso único de vida curta
([ADR-020](0020-login-social-google-e-github.md)).

## Decisão

- **Pareamento estilo device flow** no módulo `identity`. O MCP pede um pareamento
  (`POST /api/v1/auth/agent/pairings`, sem sessão) e recebe um `userCode` curto
  (`ABCD-2345`, alfabeto sem caracteres ambíguos), um `deviceSecret` e o intervalo de
  polling. O titular confere o código na tela web (`/conta/agentes`), já autenticado
  por qualquer método (senha, Google ou GitHub), e autoriza ou recusa. O MCP resgata a
  sessão com o `deviceSecret` (`POST .../pairings/token`). Quem apenas vê o código não
  rouba a sessão. O MCP **não** fala com provedores sociais: a proibição de OAuth social
  dentro do MCP do ADR-023 continua valendo; o que muda é que o pareamento cobre quem
  não tem senha.
- **Armazenamento:** tabela `agent_pairing` com só os hashes (SHA-256) do código e do
  segredo, rótulo, expiração (10 min), aprovação, recusa, consumo e último polling.
  Expirados são removidos pelo `IdentityRetentionService` (24 h após a expiração).
- **Anti-phishing:** a aprovação exige sessão web, a tela mostra rótulo e horário do
  pedido e avisa para só autorizar pedidos reconhecidos. Mensagem única para código
  inválido, expirado, usado ou recusado. Tentativas inválidas limitadas por titular e
  IP (`AuthAttemptService`), compartilhadas entre consulta, aprovação e recusa; a
  criação de pareamentos é limitada por IP. Polling mais rápido que o intervalo recebe
  `SLOW_DOWN`.
- **Sessão com tipo de cliente:** `auth_session` ganha `client_kind` (`WEB`, `MOBILE`,
  `MCP`, padrão `WEB`) e `client_label`. Sessões `MCP` têm access de 1 h e refresh
  ocioso de 90 dias (`app.auth.mcp.*`), com a rotação do refresh e o limite absoluto
  de 365 dias mantidos. `WEB` segue com 15 min e 30 dias. Um access de dias não foi
  adotado: o refresh já renova em silêncio e só ampliaria a exposição do arquivo local.
- **Revogação:** `GET /api/v1/auth/agent/sessions` lista as sessões `MCP` ativas do
  titular e `DELETE .../{id}` revoga com motivo `AGENT_REVOKED`. O
  `SessionValidationFilter` consulta a sessão a cada requisição, então a revogação vale
  na próxima chamada.
- **Cliente MCP:** `pnpm auth-pair` e a tool `login` sem argumentos iniciam o pareamento
  e devolvem só código e link (`/conta/agentes?codigo=...`); o segredo de dispositivo
  fica no processo. O refresh só apaga a sessão local em `400`/`401`; rede e `5xx`
  preservam a sessão e respondem erro temporário. A renovação é serializada entre
  processos por lock no arquivo de sessão, com releitura antes de renovar.
  `pnpm auth-login` e a tool `login` com senha continuam funcionando.
- **Só sessão não-MCP gerencia pareamentos:** aprovar, consultar e recusar respondem
  `403` (`AGENT_SESSION_FORBIDDEN`) para sessão `MCP`, antes de tocar no pareamento e
  sem consumir tentativas; assim um agente já pareado não aprova outro sozinho.

## Alternativas consideradas

### Token de acesso pessoal colado no `mcp.json`

Descartada: deixa um segredo longo em texto, exige gestão própria de revogação e de
expiração.

### OAuth social dentro do MCP

Descartada: o MCP stdio local não tem callback HTTP estável e passaria a guardar
credenciais de provedor; mantém a proibição do ADR-023.

### Tabela separada de sessões de agente

Descartada: duplicaria a rotação do refresh e a validação da sessão.

### Código na tela sem link, digitado sempre

O campo digitado existe, mas o terminal imprime um link com o código para evitar erro de
digitação. O código na URL é aceitável por valer 10 minutos, ser de uso único e não
bastar para resgatar a sessão; a rota usa `referrer: no-referrer`.

## Consequências

- Atualiza o ADR-023: a senha deixa de ser o caminho recomendado; o pareamento passa a
  ser. A tool `login` com credenciais é mantida e a senha continua passando pelo contexto
  do agente nesse caso.
- O inventário de dados lista `agent_pairing`; a sessão `MCP` guarda o rótulo informado
  pelo próprio agente (não é dado pessoal por desenho, mas o titular o vê e pode revogar).
- Sessões `MCP` vivem mais tempo; o risco de vazamento do arquivo local é tratado por
  modo `0600`, revogação por tela, rotação do refresh e access de 1 h.
- Limitação: `pnpm auth-login` e a tool `login` por senha emitem sessão `WEB` (prazos
  web), que não aparece na lista de agentes nem pode ser revogada pela tela; só o
  pareamento gera sessão `MCP`. Alinhado à spec `mcp/pairing-login`.
- Android e desktop não ganham tela de agentes neste corte. Escopos granulares de
  permissão continuam fora: o limite segue sendo o conjunto de tools do ADR-023.
- Uma resposta de refresh perdida por falha de rede depois da rotação no servidor invalida
  o refresh local; o reuso revoga a sessão e o cliente pede novo pareamento.
