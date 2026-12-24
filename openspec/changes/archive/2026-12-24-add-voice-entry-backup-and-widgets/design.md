# Design

## Context

Ver proposal.md. Já existem: folha única (`EntrySheet`) com prefill por sugestão, deep link `QuickExpenseIntents` (widget, tile, lembrete), widget Glance de sugestões, download de relatórios via `FileProvider` e `GET /api/v1/privacy/export`. O refresh de sessão do Android já é serializado por mutex em `AndroidApiClient`, compartilhado por app e widgets.

## Goals / Non-Goals

**Goals:** interpretação de fala pura e testável; reuso da folha e do deep link; nenhuma permissão ou dependência nova.

**Non-Goals:** NLU/LLM, restauração de cópia, persistir saldo para o widget.

## Decisions

1. **Reconhecimento por `RecognizerIntent`** (tela do sistema, `pt-BR`, `EXTRA_PREFER_OFFLINE`), não `SpeechRecognizer` próprio: dispensa `RECORD_AUDIO` e UI de escuta. Sem atividade que responda, o botão informa indisponibilidade.
2. **`parseSpokenExpense(texto, verbas, hoje)` em `commonMain`**, função pura que devolve centavos, id da verba, data e descrição. Testada em `commonTest` com frases reais. Regex e tabela de números; sem biblioteca nem serviço de interpretação (mandaria dado financeiro a terceiro). Só entra na lista a verba em que a pessoa pode lançar (a mesma da folha).
3. **A voz só preenche a folha**, que ganha data e descrição iniciais. O mês da folha passa a ser o da data interpretada.
4. **Atalhos dinâmicos com `ShortcutManagerCompat`** (androidx.core já presente), sobre `QuickExpenseIntents` com um extra `voz`. XML estático fixaria o `targetPackage`. Limite: só existem após a primeira abertura do app e em Android 7.1+.
5. **Widget de saldo em Glance, sem estado persistido**: consulta as verbas do mês corrente a cada atualização (30 min do sistema, após lançamento e no logout). Sem cache, então falha mostra mensagem. Usa o `available` da API; não recalcula. Até quatro verbas `LIMIT`, na ordem da API.
6. **Cópia**: nenhum endpoint novo; três consultas a mais em `TitularRightsService`. Android grava em `cacheDir/relatorios/` (mesmo `FileProvider`), substitui a cópia anterior e apaga no logout. Web baixa via blob com o cliente autenticado existente. Nome `verbas-meus-dados-AAAA-MM-DD.json`.
7. **Histórico**: sem código.
8. **Exclusão**: mais três `DELETE` em `eraseFinancialData` (`income_entry`, `month_closing_ack`, `in_app_alert`). A linha de `user_account` permanece (ADR-0023), então o `ON DELETE CASCADE` dessas tabelas nunca dispara. Acertos em verbas alheias ficam, como a autoria de lançamentos; os das verbas próprias caem com a verba. Contas já excluídas antes desta change não são limpas retroativamente.

Desktop e MCP ficam fora.

## Risks / Trade-offs

- [O reconhecedor do sistema pode processar áudio na nuvem do fornecedor] → preferir offline, avisar na primeira vez e registrar no inventário de dados e no ADR-0050.
- [Valores visíveis na tela inicial] → só com o widget que a pessoa adiciona; sem tela de bloqueio; limpo no logout.
- [Sessão expirada fora do app deixa o último saldo até a próxima atualização] → aceito, máximo de 30 min.
- [Interpretação erra] → nada é gravado sem revisão.
- [Arquivo exportado sai do controle do app] → aviso antes de gerar.

- [Contas excluídas antes desta change mantêm esses registros] → limpeza retroativa fica para decisão à parte.

## Migration Plan

Sem migração. Backend antes dos clientes; chaves novas no JSON são aditivas. Rollback é reverter o código.
