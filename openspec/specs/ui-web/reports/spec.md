# ui-web/reports Specification

## Purpose

Permitir gerar na web os relatórios por período e de apoio ao imposto de renda.

## Requirements

### Requirement: Relatórios novos na tela de relatórios
A web SHALL oferecer o relatório por período e o de apoio ao IR na tela de relatórios, mostrando só os formatos válidos para o tipo escolhido e pedindo ano em vez de datas no de IR.

#### Scenario: Gerar o relatório de IR
- **WHEN** o usuário escolhe o apoio ao IR, um ano e PDF
- **THEN** o navegador baixa o arquivo PDF

#### Scenario: Acesso premium negado
- **WHEN** a API responde `PREMIUM_REQUIRED`
- **THEN** a tela informa que o relatório faz parte do plano pago

### Requirement: Aviso antes de gerar o relatório de IR
A web SHALL exibir o mesmo aviso de limitação do arquivo quando o relatório de IR estiver selecionado, antes do botão de gerar.

#### Scenario: Tipo selecionado
- **WHEN** o usuário seleciona o apoio ao IR
- **THEN** o aviso fica visível e é lido por leitores de tela
