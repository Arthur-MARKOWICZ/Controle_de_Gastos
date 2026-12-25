# Design

## Context

Ver `proposal.md`. A navegação atual lista todos os destinos. Preferências de notificação já vivem em outro módulo; a nota da home (`/api/v1/users/me/note`) é o padrão de recurso pessoal em `identity`.

## Goals / Non-Goals

**Goals:**

- Persistir três booleanos por conta, padrão `false`, leitura sem criar linha.
- Expor GET/PUT autenticados no padrão de `/users/me/note`.
- Web consome as preferências; no boot, só os 8 destinos padrão.

**Non-Goals:**

- Canais mobile, desktop e MCP (exceto tipos gerados).
- Auto-ligar módulo porque o titular já tem carteira, perfil MEI ou agente pareado.

## Decisions

### 1. Tabela `optional_module_preference` no `identity`

- **Escolha:** uma linha por `user_id`, três `BOOLEAN NOT NULL DEFAULT FALSE`, `updated_at`. Sem linha = os três `false`, sem INSERT na leitura.
- **Por quê:** igual à nota da home; exclusão da conta apaga a linha em `eraseFinancialData` porque `user_account` permanece (ADR-0023).
- **Migration:** `V53` — `main` está em `V51` e o PR #189 reserva `V52`.

### 2. Contrato `GET`/`PUT /api/v1/users/me/preferences`

- **Escolha:** PUT substitui as três flags; `@Valid` com `@NotNull` em cada booleano.
- **Por quê:** recurso da conta autenticada; 401 sem sessão; cada titular só lê e grava a própria linha.
- **Alternativa rejeitada:** embutir em `GET /users/me` — mistura identidade com preferência de UI.

### 3. Shell web

- Destinos padrão: Visão geral, Verbas, Histórico, Metas, Gastos anuais, Assinaturas, Relatórios, Configurações.
- `Negócio` se `business`; `Agentes de IA` se `agents`; seletor de área se `carteira` ou rota `/carteira`.
- Mobile orçamento: Visão geral, Verbas, Histórico, Metas, Mais. Patrimônio: sem Mais.
- Enquanto as preferências carregam, o shell trata os três módulos como `false`.

### 4. ContextFilter

- Oculto quando `modules.business === false`; contexto efetivo `ALL`.

## Risks / Trade-offs

- Quem já usa Carteira/MEI/MCP precisa reativar o módulo em Configurações ou pelo endereço direto; dados não são apagados.
- Snapshot OpenAPI e `mcp/src/generated/api.d.ts` mudam; o MCP não ganha lógica nova.

## Migration Plan

Aplicar `V53` no deploy. Rollback: dropar a tabela; clientes antigos ignoram o endpoint novo.

## Open Questions

Nenhuma: o escopo foi aprovado na issue #183.
