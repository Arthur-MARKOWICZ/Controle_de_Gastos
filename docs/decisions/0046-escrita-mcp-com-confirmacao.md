# ADR-0046: Escopo ampliado do MCP com confirmação de toda escrita

## Status

Aceito. Substitui em parte o [ADR-023](0023-mcp-cliente-rest-stdio.md) (escopo das tools e
proibição de excluir lançamentos e de mexer em renda e aportes) e complementa o
[ADR-0040](0040-pareamento-de-agentes-mcp.md).

## Data

2026-12-23

## Contexto

O MCP cobria uma fração da API (issue #148). Ampliar a escrita só é aceitável se a pessoa
confirmar cada ação, e o próprio modelo não pode ser quem confirma.

## Decisão

- Leitura: total por texto e verba, resumo do período, linha do tempo, sugestões, recorrências,
  assinaturas, renda, renda extra, carteira, alertas, o resource do resumo do mês e dois prompts.
- Escrita: registrar, editar e excluir gasto, registrar aporte, criar e editar verba, alterar a
  renda mensal e registrar e excluir renda extra.
- Toda escrita passa por uma única função no servidor MCP. Em apps com *elicitation*, ela pergunta
  e só executa com aceite e o campo marcado (limite de 5 minutos). O resumo de edição e exclusão
  usa os dados lidos da API.
- Sem *elicitation*, a escrita é bloqueada, salvo se o titular ligar, na tela web, a permissão
  daquele agente (`auth_session.unconfirmed_writes`, desligada por padrão). Sessão `MCP` não
  altera a permissão (`403`). Falha ao consultá-la bloqueia.
- Rejeitados: argumento `confirm` ou token de prévia (o modelo preenche) e variável no `mcp.json`
  (um agente que edita arquivos se liberaria).
- Continuam fora: perfil além do e-mail, arquivar verba, OAuth social e transporte remoto.

## Consequências

- **A API não bloqueia escritas de sessão `MCP`**: ela não sabe se houve confirmação. A regra é do
  servidor MCP e não protege contra quem tenha o arquivo de sessão.
- A sessão do login por senha é `WEB`: não tem a permissão e poderia chamar a rota que a altera;
  nenhuma tool a chama. Risco aceito.
- Um app que aceita a pergunta sozinho (*auto-approve*) foge do controle do servidor.
- Mais dados chegam ao assistente de IA (renda, carteira, linha do tempo).
