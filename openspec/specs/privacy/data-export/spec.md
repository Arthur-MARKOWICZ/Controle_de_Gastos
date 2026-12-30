# privacy/data-export Specification

## Purpose
Permite ao titular obter uma cópia completa e legível dos próprios dados, pela API e pelos clientes Android e web.

## Requirements

### Requirement: Cópia inclui todos os dados financeiros do titular
A exportação SHALL incluir, além do que já entrega, as rendas extras (inclusive removidas), os acertos em que o titular pagou ou recebeu, os gastos pendentes pedidos pelo titular e os fechamentos de mês vistos, com dinheiro como string decimal de duas casas.

#### Scenario: Proprietário com renda extra
- **GIVEN** o titular registrou renda extra de "250.00"
- **WHEN** ele exporta
- **THEN** ela aparece na cópia com valor "250.00"

#### Scenario: Participante com acerto
- **GIVEN** o titular pagou "40.00" num acerto de verba compartilhada
- **WHEN** ele exporta
- **THEN** o acerto aparece, identificando a outra parte só por identificador

#### Scenario: Gasto pendente
- **GIVEN** o titular pediu um gasto de "90.00" que aguarda aprovação
- **WHEN** ele exporta
- **THEN** o pendente aparece na cópia com valor "90.00"
- **AND** não aparece na cópia de nenhum outro usuário, nem na do dono da verba

#### Scenario: Terceiro
- **GIVEN** um acerto entre duas outras pessoas
- **WHEN** o titular exporta
- **THEN** ele não aparece

#### Scenario: Sem autenticação
- **WHEN** a exportação é pedida sem sessão
- **THEN** a API responde 401

### Requirement: Baixar a cópia no Android e na web
O Android e a web SHALL oferecer "Baixar cópia dos meus dados", gratuita, que entrega um arquivo JSON datado, e MUST avisar que o arquivo contém dados financeiros e não serve para restauração.

#### Scenario: Android
- **WHEN** a pessoa pede a cópia e confirma o aviso
- **THEN** o app abre o seletor do sistema para salvar ou compartilhar o arquivo

#### Scenario: Web
- **WHEN** a pessoa pede a cópia e confirma o aviso
- **THEN** o navegador baixa o arquivo

#### Scenario: Falha
- **WHEN** a exportação falha
- **THEN** o cliente mostra erro e não entrega arquivo parcial

#### Scenario: Cópia temporária no aparelho
- **WHEN** a pessoa sai da conta no Android
- **THEN** o arquivo temporário da cópia é apagado do armazenamento do app

### Requirement: Cópia inclui a divisão de renda salva
A exportação SHALL incluir o modelo, as partes e os percentuais da divisão salva do titular, e somente a dele.

#### Scenario: Titular com divisão salva
- **WHEN** ele exporta
- **THEN** a cópia traz o modelo e cada parte com nome, tipo e percentual

#### Scenario: Terceiro
- **WHEN** outra pessoa exporta
- **THEN** a divisão do titular não aparece
