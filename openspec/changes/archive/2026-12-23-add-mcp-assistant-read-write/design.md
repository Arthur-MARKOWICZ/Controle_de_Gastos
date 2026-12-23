## Context

O MCP (`mcp/`) é um cliente REST via stdio (ADR-0023) pareado por código (ADR-0040). `GET /api/v1/history` já filtra por texto e verba e devolve `matchedTotal`, então não há agregação nova no backend. `auth_session` já tem `client_kind`, e `AgentController` já recusa sessões `MCP` nas rotas de pareamento. O SDK instalado (1.32.2) oferece *elicitation*.

## Goals / Non-Goals

**Goals:** uma única porta de confirmação para todas as escritas; nenhuma mudança de regra de negócio no backend além da permissão.

**Non-Goals:** defender contra agente mal-intencionado com acesso ao arquivo de sessão; transporte remoto; Android e desktop.

## Decisions

1. **Uma função de confirmação no MCP** (`confirmWrite(resumo)`), chamada por toda tool de escrita. Com capacidade `elicitation` do cliente: pergunta e exige `accept` com o campo marcado. Sem ela: consulta a permissão na API; desligada ou erro, bloqueia.
   - Alternativa rejeitada: argumento `confirm: true` ou tool de prévia com token. O próprio modelo consegue preencher.
2. **A permissão fica em `auth_session`** (`unconfirmed_writes`, `boolean not null default false`, próxima migração livre). Rotas: `PUT /api/v1/auth/agent/sessions/{id}/unconfirmed-writes` `{"allowed": bool}` (só sessão não `MCP`, `404` para alheia) e `GET /api/v1/auth/agent/sessions/current`.
   - Alternativa rejeitada: variável no `mcp.json`. Um agente que edita arquivos se liberaria.
3. **A API não bloqueia escritas de sessão `MCP`.** Ela não tem como saber se houve confirmação; a regra é do servidor MCP.
4. **Resumo de edição e exclusão vem da API.** Não há `GET` de um lançamento: a tool exige a data, busca em `/history` (`from` = `to`) e localiza o id, percorrendo as páginas. Renda extra: exige o mês e busca em `/income/extra`. Não achou, erro.
   - Alternativa rejeitada: endpoint novo só para isso.
   - A edição reenvia verba, valor e descrição (a API substitui os três); o que o modelo omitir é preenchido com o valor atual.
5. **Total por texto e verba** usa `matchedTotal`, sem código novo no backend.
6. **Resumo por finalidade** usa `/history/summary` (`purposeTotals`), sem tool separada para `/reports/expenses-by-purpose`.
7. **Login por senha permanece.** A sessão é `WEB`: não tem permissão, então só escreve com confirmação.
8. **ADR novo** registra o escopo ampliado, a confirmação e o limite da decisão 3.

## Risks / Trade-offs

- [Vários apps podem não suportar a pergunta] → ficam só leitura; a mensagem aponta a opção.
- [App aceita a pergunta sozinho (auto-approve)] → fora do alcance do servidor; documentar no README.
- [Tempo limite padrão do SDK é curto para uma pessoa responder] → usar 5 minutos; estouro cancela.
- [Sessão do login por senha poderia chamar a rota de permissão] → nenhuma tool a chama; aceito e registrado no ADR.
- [Carteira ampliada muda o resumo de investimentos] → a tool repassa a resposta; regerar os tipos após o merge e revisar o número da migração e do ADR.

## Migration Plan

Publicar backend e web antes de atualizar o MCP. Rollback: voltar o MCP; a coluna com padrão `false` pode ficar.
