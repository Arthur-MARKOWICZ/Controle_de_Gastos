# ADR-0050: Voz pelo reconhecedor do sistema, cópia dos dados e widget de saldo

## Status

Aceito. Complementa o [ADR-0023](0023-exclusao-do-titular-e-fks-de-autoria.md), o
[ADR-0004](0004-kmp-android-primeiro.md) e o
[ADR-0043](0043-assinaturas-contas-a-pagar-e-ponto-premium.md).

## Data

2026-12-23

## Contexto

A issue #152 pede conveniência: lançar por voz, guardar uma cópia dos próprios dados e
ter mais atalhos no Android.

## Decisão

- **Voz pelo reconhecedor do sistema** (`RecognizerIntent`, `pt-BR`, preferência
  offline). O app não pede `RECORD_AUDIO`, não grava áudio e não persiste nem registra a
  transcrição. Há aviso no primeiro uso. A interpretação é local, em `shared`
  (`parseSpokenExpense`), sem serviço de linguagem. A voz só preenche a folha.
- **Cópia dos dados** sobre `GET /api/v1/privacy/export`, gratuita, no Android e na web,
  como arquivo JSON datado. Não serve para restauração.
- **Exclusão da conta** apaga também rendas extras, fechamentos vistos e alertas. Contas
  excluídas antes desta decisão não são limpas retroativamente.
- **Widget de saldo** em Glance, só na tela inicial, sem estado persistido: consulta a
  API a cada atualização, mostra até quatro verbas de limite e nenhum valor se falhar.
- **O plano grátis não limita o histórico por ora.** Não há gate novo; o `PremiumAccess`
  não muda.

## Consequências

- O reconhecedor do fornecedor do aparelho pode processar o áudio na nuvem.
- Nomes e saldos ficam visíveis na tela inicial de quem adiciona o widget.
- Depois de salva ou compartilhada, a cópia sai do controle do app.
- Voz, atalhos e widget não existem no iOS, no desktop nem no MCP.
