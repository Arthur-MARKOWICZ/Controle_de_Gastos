# Tasks

## 1. Backend (TDD)

- [x] 1.1 Testes e implementação do modelo e do parser xlsx (tipos de célula, exemplo/linhas vazias, colunas faltando, 500/501 linhas, não-xlsx, zip que expande demais); verificar com `./gradlew test`.
- [x] 1.2 Testes e implementação da prévia: situações, motivos, duplicados por contagem e isolamento entre usuários; verificar com teste de integração que nada é gravado.
- [x] 1.3 Testes e implementação da confirmação: transação única, revalidação, `acceptDuplicate`, lock por titular, sem lançamento em verba; verificar com teste de repetição concorrente.
- [x] 1.4 Endpoints, erros (400/401/413) e logs sem dados; verificar com testes de API e Spring Modulith.
- [x] 1.5 Regenerar o contrato OpenAPI e os clientes (ADR-0037); verificar com a checagem de contrato do projeto.

## 2. Web

- [x] 2.1 Cliente da API (modelo, prévia, confirmação) com testes em `web/src/lib`.
- [x] 2.2 Botão no hub e no estado vazio e diálogo com passos, prévia e confirmação; testes de componente para marcações, erro e teclado.

## 3. Android

- [x] 3.1 Contrato e gateway (modelo, prévia multipart, confirmação) com testes.
- [x] 3.2 Botão no hub e no estado vazio, tela com passos e prévia, seletor de arquivo e compartilhamento do modelo; testes de UI no `shared` e build do `androidApp`.

## 4. Documentação

- [x] 4.1 ADR-0049 (importação da carteira por planilha, emendando o ADR-0034), intent `rastreamento-investimentos` e inventário de `docs/privacy` (arquivo transitório; lotes iguais aos manuais); revisar contra proposal.md.

## 5. Integração

- [x] 5.1 Rodar as verificações do README.md e percorrer baixar → preencher → prévia → confirmar na web e no emulador, incluindo um arquivo salvo por uma planilha real.
