## ADDED Requirements

### Requirement: Unconfirmed writes toggle with warning
Cada agente conectado SHALL ter a opção **Permitir escrita e exclusão sem confirmação**, desligada por padrão. A tela MUST explicar que, sem a opção, apps que não pedem confirmação só consultam; e, antes de ligar, avisar que o agente poderá criar, alterar e excluir dados sem perguntar, que uma exclusão pode não ter volta e que o risco é da pessoa.

#### Scenario: Ligar
- **WHEN** o titular liga a opção e confirma o aviso
- **THEN** o agente aparece com a permissão ligada

#### Scenario: Cancelar o aviso
- **WHEN** o titular cancela o aviso
- **THEN** a opção continua desligada

#### Scenario: Desligar
- **WHEN** o titular desliga a opção
- **THEN** ela é desligada sem aviso

#### Scenario: Falha ao salvar
- **WHEN** a API falha
- **THEN** a tela informa o erro e mostra o valor anterior

## MODIFIED Requirements

### Requirement: Approval screen states what the agent can do
A tela Autorizar agente SHALL informar o que o agente pode fazer (ler dados financeiros; criar, alterar e excluir lançamentos, verbas e renda com confirmação) e o que não pode (editar perfil, arquivar verba). Código desconhecido, expirado ou já usado MUST mostrar uma mensagem única, sem indicar o motivo.

#### Scenario: Limites do agente
- **WHEN** a tela de autorização é exibida
- **THEN** ela lista o que o agente pode e não pode fazer
