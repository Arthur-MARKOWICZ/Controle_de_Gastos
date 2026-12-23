# Tasks

## 1. Decisão e dados de teste

- [x] 1.1 Escrever o ADR da importação (contrato, coluna, não retenção) no próximo número livre; verificar que o número não colide com `main` nem branches abertas.
- [x] 1.2 Obter com o titular do projeto arquivos reais anonimizados (OFX e CSV, extrato e fatura) e salvar em `backend/src/test/resources/imports/`; verificar que não há nome, conta, documento ou valor real. Sem eles, registrar a pendência e usar amostras sintéticas.
  - **Pendência:** não há arquivos reais anonimizados; usadas amostras sintéticas. Validar o parser com arquivos reais de banco antes de divulgar o recurso.

## 2. Leitura de arquivos (TDD)

- [x] 2.1 Testes falhando e parser CSV (cabeçalhos, separador, aspas, datas, valores, sinal por origem, codificação, linhas rejeitadas); verificar com o teste do parser.
- [x] 2.2 Testes falhando e parser OFX SGML e XML (`STMTTRN`, `FITID`, `ACCTID`, sem `FITID`); verificar com o teste do parser.
- [x] 2.3 Impressão digital e normalização de descrição, cobrindo compras idênticas e reexportação; verificar por teste unitário.

## 3. API (TDD)

- [x] 3.1 Migração com `import_fingerprint` e índice único parcial, e campo em `LedgerEntry`; verificar que a aplicação sobe com `ddl-auto: validate` nos testes.
- [x] 3.2 Pré-visualização: sugestão de verba, situações das linhas, limites (tamanho e 1.000 linhas), erros, nada gravado; verificar por teste de integração com autenticado/anônimo e histórico alheio.
- [x] 3.3 Confirmação: atômica, verbas próprias apenas (participante e terceiro recusados), reimportação, gasto excluído, concorrência (`409`); verificar por teste de integração.
- [x] 3.4 Configurar limites de multipart em memória e conferir que logs não têm nome de arquivo, descrição ou valor; verificar por teste com arquivo acima do limite.
- [x] 3.5 `make api-contract-regenerate` e regenerar tipos dos clientes; verificar que a checagem de contrato passa.
- [x] 3.6 Atualizar `docs/privacy/inventario-de-dados.md` (arquivo transitório e impressão digital) e conferir a exportação/exclusão do titular; verificar pelos testes de privacidade.

## 4. Web

- [x] 4.1 Chamadas de preview e confirmação em `web/src/lib/api.ts` com teste.
- [x] 4.2 Tela de importação (seguindo `DESIGN.md`), com acesso a partir de Gastos, marcação padrão, troca de verba, aviso de mês anterior e erros; verificar por teste de componente e no navegador, nos temas claro e escuro e em largura de celular.
  - **Observação:** em 375 px o `AppShell` compartilhado já estoura a largura (também em `/verbas`); a tela de importação foi conferida com o shell contido no navegador.

## 5. Verificação final

- [x] 5.1 Rodar as verificações do `README.md` e importar um arquivo de ponta a ponta duas vezes; a segunda não cria lançamentos.
