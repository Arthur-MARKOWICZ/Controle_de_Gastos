# ui-mobile/reports Specification

## Purpose

Permitir gerar no Android os relatórios por período e de apoio ao imposto de renda e compartilhar o arquivo.

## Requirements

### Requirement: Relatórios novos no app
O app SHALL oferecer os dois relatórios na tela de relatórios, mostrando só os formatos válidos para o tipo escolhido, e abrir o compartilhamento com o arquivo gerado.

#### Scenario: Compartilhar PDF
- **WHEN** o usuário gera um relatório em PDF
- **THEN** o compartilhamento abre com o arquivo do tipo `application/pdf`

#### Scenario: Acesso premium negado
- **WHEN** a API responde `PREMIUM_REQUIRED`
- **THEN** o app informa que o relatório faz parte do plano pago

### Requirement: Aviso antes de gerar o relatório de IR
O app SHALL exibir o mesmo aviso de limitação do arquivo quando o relatório de IR estiver selecionado.

#### Scenario: Tipo selecionado
- **WHEN** o usuário seleciona o apoio ao IR
- **THEN** o aviso aparece antes do botão de gerar
