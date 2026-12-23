# Tasks

Comece cada tarefa de regra pelo teste falhando (TDD), com dados sintéticos.

## 1. Arquitetura

- [x] 1.1 Escrever o ADR-0047 (reporting lê investments, emenda o ADR-0034) e verificar o link nos dois ADRs
- [x] 1.2 Expor a leitura nomeada em `investments` e ajustar `ModularityTest`; verificar que ele passa e que só `reporting` depende de `investments`

## 2. Documento e formatos

- [x] 2.1 Evoluir `ReportDocument` para título, aviso e várias tabelas com células numéricas; testes: XLSX numérico, nome começando com `=` como texto, CSV dos três relatórios sem mudança
- [x] 2.2 Adicionar OpenPDF e a escrita em PDF; teste extrai o texto e confere acentos, aviso antes das tabelas e várias páginas
- [x] 2.3 Restringir formatos por tipo; teste de 400 para CSV nos novos e PDF nos antigos

## 3. Relatórios novos (backend)

- [x] 3.1 Relatório por período conforme `reporting/period-summary`; testes unitários de comparativo, meses inválidos e patrimônio
- [x] 3.2 Relatório de apoio ao IR conforme `reporting/tax-support`; testes de rendimentos, posição nas duas datas, CDB vencido e iniciado no ano, ano inválido e aviso
- [x] 3.3 Endpoints com `PremiumAccess`; teste de integração com proprietário, participante, dependente, terceiro, 401, 403 e `no-store`
- [x] 3.4 Regenerar `docs/api/openapi.yaml` e os tipos gerados pelos comandos do README; o teste de contrato passa

## 4. Web

- [x] 4.1 Novos tipos na tela de relatórios (formatos por tipo, ano no IR, aviso, mensagem premium, download); testes de componente e de acessibilidade passam

## 5. Android

- [x] 5.1 Novos tipos no `shared` e no cliente Android (formatos por tipo, ano, aviso, mensagem premium, MIME de PDF); testes de cliente e de UI passam

## 6. Verificação final

- [x] 6.1 Rodar as verificações do README, gerar os dois relatórios com dados sintéticos e abrir PDF e XLSX para conferir layout e soma
- [x] 6.2 Conferir na web e no emulador Android o download e o compartilhamento
