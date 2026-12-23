# ui-web/statement-import Specification

## Purpose

Define na web o fluxo de enviar um extrato ou fatura, revisar as transações reconhecidas e confirmar quais viram gastos.

## Requirements

### Requirement: Enviar, revisar e confirmar
A web SHALL permitir escolher o arquivo e o tipo (extrato ou fatura), mostrar a pré-visualização e só gravar após confirmação explícita. Linhas novas vêm marcadas; possíveis duplicatas desmarcadas; já importadas, ignoradas e rejeitadas não podem ser marcadas. A verba de cada linha pode ser trocada entre as verbas próprias.

#### Scenario: Importação concluída
- **WHEN** a pessoa revisa e confirma
- **THEN** a tela informa quantos gastos foram criados e eles aparecem no histórico

#### Scenario: Aviso de lançamentos antigos
- **WHEN** há linha marcada de mês anterior ao corrente
- **THEN** a tela avisa que saldos acumulados podem mudar

#### Scenario: Erro no arquivo
- **WHEN** a API recusa o arquivo
- **THEN** a tela mostra o motivo e permite escolher outro

#### Scenario: Uso por teclado e leitor de tela
- **WHEN** a pessoa usa só o teclado ou leitor de tela
- **THEN** arquivo, marcação, verba e confirmação têm rótulo e são operáveis
