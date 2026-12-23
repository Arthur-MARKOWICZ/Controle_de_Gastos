## 1. Permissão por agente (backend)

- [x] 1.1 Teste de integração falhando para ligar, desligar, `403` de sessão `MCP`, `404` de sessão alheia, padrão desligado e `current`; verificar que falha
- [x] 1.2 Migração, campo em `AuthSession`, serviço e rotas; verificar que o teste 1.1 passa
- [x] 1.3 Regerar `docs/api/openapi.yaml` e os tipos do MCP e da web; verificar `pnpm check:api` e o teste de contrato

## 2. Tela de agentes (web)

- [x] 2.1 Testes em `AgentsPage.test.tsx` para ligar com aviso, cancelar, desligar e falha; verificar que falham
- [x] 2.2 Opção por agente com `ConfirmDialog` e texto do aviso, métodos no `auth-client` e novo "Pode / Não pode"; verificar testes, lint e build
- [x] 2.3 Conferir a tela no navegador em largura de celular e desktop, com teclado

## 3. Confirmação e escrita (MCP)

- [x] 3.1 Testes em `server.test.ts` para aceite, recusa, tempo esgotado, app sem suporte, permissão ligada e erro na consulta; verificar que falham
- [x] 3.2 `confirmWrite` aplicado a `register_expense`, `create_envelope` e `update_envelope`; verificar que 3.1 passa
- [x] 3.3 Teste e correção do `wealthAllocation` em `update_envelope`
- [x] 3.4 Tools de editar e excluir gasto e registrar aporte, com resumo lido da API; verificar testes, inclusive alvo não encontrado e gasto pendente
- [x] 3.5 Tools de renda mensal e renda extra; verificar testes

## 4. Leitura, resource e prompts (MCP)

- [x] 4.1 `list_expenses` com texto e verba sobre `/history`, total e padrão de 20 itens; verificar teste
- [x] 4.2 Tools de resumo do período, linha do tempo, sugestões, recorrências, assinaturas, renda, carteira e alertas; verificar um teste por tool e `AUTH_REQUIRED`
- [x] 4.3 Resource do resumo do mês e os dois prompts; verificar testes

## 5. Documentação e verificação

- [x] 5.1 ADR novo, nota de substituição parcial no ADR-0023 e `docs/privacy/inventario-de-dados.md`; verificar links
- [x] 5.2 `mcp/README.md` com tools, confirmação, opção da web e privacidade; verificar a lista contra `MCP_TOOL_NAMES`
- [x] 5.3 Rodar as verificações do `README.md` e testar com um app que suporta a pergunta e um que não suporta; registrar o que não foi testado
