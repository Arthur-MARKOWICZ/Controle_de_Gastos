# Design

## Context

Veja `proposal.md` para a motivação. Estado atual relevante:

- O padrão de dado por usuário com `user_id` como chave já existe em
  `notification_preference` (V20): entidade JPA, repositório, serviço que usa
  `AuthenticationService.currentUserId()` e controller com `GET`/`PUT`.
- Exportação e exclusão do titular são feitas por SQL direto em
  `TitularRightsService`; cada tabela por usuário aparece nos dois fluxos e em
  `docs/privacy/inventario-de-dados.md`.
- A exclusão da conta é lógica (ADR-0023): a linha de `user_account` fica, então
  `ON DELETE CASCADE` nunca dispara no fluxo normal. É o `eraseFinancialData`
  que apaga as tabelas do titular.
- Web: `api.ts` concentra o client; a `Dashboard.tsx` monta os painéis da
  visão geral. Android: contrato + gateway + tela em `mobile/shared`.
- O contrato OpenAPI é gerado do código (ADR-0037).

## Goals / Non-Goals

**Goals:**
- Uma nota por usuário, igual em web e Android, com autosave.
- Seguir o padrão de `notification_preference` para não inventar estrutura nova.

**Non-Goals:**
- Controle de concorrência entre dispositivos, histórico de versões, busca ou
  qualquer tratamento do texto (sem parse, sem markdown).
- Desktop (Tauri) e MCP: ficam fora deste corte, como declarado no proposal.

## Decisions

**1. A nota fica no módulo `identity`, sem módulo novo.**
É um dado pessoal da conta, não um domínio de negócio. Um módulo `notes` exigiria
ADR (regra do projeto) para guardar uma única coluna de texto.
Alternativa rejeitada: módulo `notes` próprio, que é custo de ADR e de
fronteira Modulith sem ganho.

**2. Tabela `user_note` com `user_id` PK, `text`, `updated_at`.**
Migration `V27__create_user_note.sql`: `user_id UUID PRIMARY KEY REFERENCES
user_account(id) ON DELETE CASCADE`, `text TEXT NOT NULL`, `updated_at
TIMESTAMPTZ NOT NULL` e `CHECK (char_length(text) <= 2000)` como defesa em
profundidade. Sem linha significa nota vazia: a leitura não cria linha
(`updatedAt` nulo), o `PUT` faz upsert.
Alternativa rejeitada: coluna em `user_account`, que mistura dado de
credencial com conteúdo livre e engorda uma tabela quente de login.

**3. Endpoint `GET`/`PUT /api/v1/users/me/note`, `PUT` substitui tudo.**
Fica sob `/users/me`, junto de `UserController`, em controller próprio
(`UserNoteController`) para não crescer o `UserController`. Resposta
`{ text, updatedAt }`. Última escrita vence; sem `ETag`/`If-Match`.
Alternativa rejeitada: versionamento otimista com 409, que exige UX de
conflito para uma nota pessoal e é complexidade sem pedido.

**4. Validação no serviço, não só no controller.**
Texto nulo ou acima de 2.000 caracteres lança `IllegalArgumentException`,
que o handler de erros já mapeia para 400 (mesmo caminho de
`NotificationController`). O limite é contado em caracteres (`String.length()`),
igual ao `maxLength` do campo nos clientes; a coluna usa `char_length`.
Texto vazio é válido. O texto não é normalizado nem aparado: o que a pessoa
digita é o que volta.

**5. Titular: exportar e apagar explicitamente.**
`TitularRightsService` ganha `userNote` na exportação (só se houver linha) e
`DELETE FROM user_note WHERE user_id = ?` em `eraseFinancialData`, porque a
exclusão lógica não dispara o cascade. `inventario-de-dados.md` ganha a linha da
tabela (finalidade, retenção "até a exclusão da conta", exportada). O texto da
nota nunca vai para log nem para mensagem de erro.

**6. Autosave no cliente com debounce e flush na saída.**
Web: componente `HomeNote` com debounce de 800 ms e estado
`idle | saving | saved | error` em região `role="status"`. Envia só a última
versão (descarta resposta de gravação antiga se já há texto mais novo). Ao
desmontar ou ao `pagehide`, faz flush da gravação pendente. Não substitui o
texto local pela resposta da API depois de editar, para não "comer" o que a
pessoa digitou durante o salvamento. Android: o mesmo ciclo num controller
no padrão de `ReminderSettingsController`, flush ao sair da tela.
Alternativa rejeitada: botão "Salvar", que contradiz "ponho o que quiser" e
perde texto quando a pessoa esquece de clicar.

**7. Local do card.**
Web: painel na visão geral, depois do `MonthSummary` e antes do grid de verbas,
reutilizando as classes `panel`/`panelHeader` da `Dashboard`. Android: card na
home (`MonthWorkspaceScreen`), abaixo do resumo. A nota não depende do mês: trocar
o mês não recarrega nem apaga o texto digitado.

**Canais.** API, web e Android são cobertos. Desktop (Tauri) e MCP ficam fora.
iOS compila do mesmo código KMP, mas não é declarado testado.

## Risks / Trade-offs

- [Duas abas ou dois aparelhos editando ao mesmo tempo, e um sobrescreve o outro]
  → Aceito e documentado: última escrita vence. A nota é pessoal e curta.
- [Perda de texto se a aba fecha antes do debounce] → Flush em `pagehide`/saída de
  tela e estado "Salvando…" visível; é melhoria de melhor esforço, não garantia.
- [Dado sensível digitado livremente (senhas, números de cartão)] → A nota é
  texto livre guardado em claro, como o restante do banco. Mitigação: dica na UI
  para não guardar senhas, nota privada ao dono, fora de logs, exportável e
  apagável. Criptografia em repouso específica fica fora deste corte.
- [Resposta de gravação atrasada sobrescreve texto novo no cliente] → O cliente
  só aplica o estado "salvo" se não há edição pendente mais nova.

## Migration Plan

1. `V27` só cria tabela nova (expand, sem impacto em dados existentes). Rollback:
   remover o endpoint e, se preciso, `DROP TABLE user_note` em migration futura.
2. Regenerar `docs/api/openapi.yaml` e os clientes gerados do MCP/mobile se o
   projeto os versiona.
3. Backend sobe antes dos clientes; clientes antigos ignoram o endpoint novo.
