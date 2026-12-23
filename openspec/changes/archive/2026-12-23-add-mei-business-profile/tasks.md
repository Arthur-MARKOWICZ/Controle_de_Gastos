# Tasks

## 1. Decisões e fontes

- [x] 1.1 Escrever o ADR-0049 (módulo `business`, contrato, dados) e atualizar o inventário em `docs/privacy/`; verificar links e que o número segue livre (0048 foi usado pela #149)
- [x] 1.2 Conferir em fonte oficial os limites (LC 123/2006, LC 238/2026) e o vencimento do DAS no dia 20; registrar URL e data no ADR-0049

## 2. Backend: perfil, contexto e orçamento (TDD)

- [x] 2.1 Migração Flyway (conferir o próximo número livre) com tabelas, `envelope.context` e tipos de alerta; verificar com os testes de migração
- [x] 2.2 Perfil de negócio com premium, desativação e autorização; testes do spec `business-profile` e de fronteira de módulos passam
- [x] 2.3 Contexto da verba (criar, trocar, "Sem categoria", proprietário/participante/terceiro); testes do spec `business-context` passam
- [x] 2.4 Separado/junto no teto de renda, resumo mensal e troca de modo; testes dos cenários passam
- [x] 2.5 Projeção de saldo e fechamento de mês ignorando PJ no modo separado; testes dos deltas do `ledger` passam

## 3. Backend: receitas, limite, DAS e alertas (TDD)

- [x] 3.1 Receitas do negócio (registrar, listar por ano, remover); testes de validação e autorização passam
- [x] 3.2 `MeiLimits` e resumo anual; testes de 2026, 2027, 2028, proporcional e autônomo passam
- [x] 3.3 Alertas de 80% e 100% com opt-in e unicidade; testes dos cenários passam
- [x] 3.4 Status e marcação do DAS; testes de vencimento, abertura e idempotência passam
- [x] 3.5 Job de lembrete do DAS, preferências compatíveis e texto do push sem valores; testes com relógio fixo passam
- [x] 3.6 Exportação e exclusão do titular com os dados novos; testes de `privacy` passam
- [x] 3.7 Regenerar `docs/api/openapi.yaml` e os tipos dos clientes; o teste de contrato passa

## 4. Web

- [x] 4.1 Área "Negócio" (perfil, receitas, limite, DAS, aviso do contador); testes de componente e de acessibilidade passam
- [x] 4.2 Contexto no formulário de verba, filtro Pessoal/Negócio e preferências novas; testes passam e nada muda sem perfil
- [x] 4.3 Alertas e service worker com os tipos novos; testes passam

## 5. Android

- [x] 5.1 Contratos e tela "Negócio" a partir de "Mais", com o aviso do contador; testes de UI (jvmTest) passam
- [x] 5.2 Contexto na verba, filtro, preferências e alertas novos; testes passam e o APK de debug compila

## 6. Integração

- [x] 6.1 Rodar as verificações do `README.md`, conferir que o desktop não soma verbas PJ por conta própria e validar o fluxo na web; registrar o resultado

## Resultado da verificação (2026-12-23)

- Backend `./gradlew check`: 1591 testes, 0 falhas. jvmTest: 391, 0; unitários Android: 99, 0; Kover e APK de debug OK.
- Web (tsc, lint, 781 testes com cobertura, build), MCP (162), desktop (205 vitest e `cargo test`), produção (`infra/test-production-config.sh`) e `openspec validate --strict`: OK.
- Desktop não soma verbas por conta própria; só ganhou o texto dos avisos novos.
- Web no navegador (API e Postgres locais descartáveis): ativar MEI, registrar receita (85% com aviso), marcar DAS, criar verba do negócio fora dos totais. Android e iOS não foram vistos em aparelho/emulador.
- Correções do verify (troca de contexto em verba existente e `countsInPersonalBudget`): suíte completa refeita; a ação nova não foi vista no navegador nem em aparelho.
