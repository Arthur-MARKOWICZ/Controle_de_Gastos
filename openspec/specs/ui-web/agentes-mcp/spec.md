# agentes-mcp Specification

## Purpose

Descreve a página /conta/agentes: aprovar o código de pareamento, guia de configuração do agente, ideias de uso e lista de agentes conectados.

## Requirements

### Requirement: Approval screen is the focus of the page
A página `/conta/agentes` SHALL exigir sessão e, ao abrir com um código de pareamento (campo digitado ou parâmetro `codigo` na URL), mostrar como elemento principal a tela **Autorizar agente** com os botões **Autorizar** e **Recusar**. A tela MUST exibir o código, o rótulo do dispositivo e há quanto tempo o pedido foi feito, além de um aviso para só autorizar pedidos reconhecidos.

#### Scenario: Abrir pelo link do terminal
- **GIVEN** um pareamento pendente com rótulo "Cursor em notebook"
- **WHEN** o titular abre `/conta/agentes?codigo=ABCD-1234` logado
- **THEN** a tela mostra o código, o rótulo, o tempo do pedido, o que o agente pode e não pode fazer e os botões Autorizar e Recusar

#### Scenario: Digitar o código
- **WHEN** o titular abre a página sem código e digita um código válido
- **THEN** a mesma tela de autorização é exibida antes de qualquer aprovação

#### Scenario: Autorizar
- **WHEN** o titular confirma em Autorizar
- **THEN** a tela informa que o agente foi autorizado

#### Scenario: Recusar
- **WHEN** o titular confirma em Recusar
- **THEN** o código deixa de valer e a tela informa que o pedido foi recusado

#### Scenario: Código inválido
- **WHEN** o código é desconhecido, expirado ou usado
- **THEN** a tela mostra a mesma mensagem genérica nos três casos

#### Scenario: Sem sessão
- **WHEN** a página é aberta sem sessão, com ou sem código
- **THEN** o titular é levado ao login e volta à mesma página, com o código preservado

### Requirement: Approval screen states what the agent can do
A tela Autorizar agente SHALL informar o que o agente pode fazer (ler dados financeiros; criar, alterar e excluir lançamentos, verbas e renda com confirmação) e o que não pode (editar perfil, arquivar verba). Código desconhecido, expirado ou já usado MUST mostrar uma mensagem única, sem indicar o motivo.

#### Scenario: Limites do agente
- **WHEN** a tela de autorização é exibida
- **THEN** ela lista o que o agente pode e não pode fazer

### Requirement: Setup guide is secondary
A página SHALL manter, recolhido por padrão, o passo a passo para Cursor, Claude Desktop e Claude Code, com snippet de `mcp.json` já contendo a URL da API do ambiente e botão de copiar, aberto por padrão apenas quando o titular não tem agentes conectados e não há código. A página MUST NOT exibir senha, token nem segredo de dispositivo.

#### Scenario: Snippet com a URL da API
- **WHEN** o titular expande o guia
- **THEN** o snippet traz a URL da API do ambiente atual

#### Scenario: Primeiro acesso
- **GIVEN** um titular sem agentes conectados
- **WHEN** abre a página sem código
- **THEN** o guia aparece expandido

### Requirement: Connected agents list
A página SHALL listar os agentes conectados (rótulo, conexão, último uso) em seção recolhível com ação **Revogar** e confirmação, e mostrar estado vazio com orientação quando não houver nenhum.

#### Scenario: Revogar
- **WHEN** o titular revoga um agente e confirma
- **THEN** o agente sai da lista

#### Scenario: Estado vazio
- **WHEN** não há agentes conectados
- **THEN** a lista mostra o estado vazio com o passo a passo

### Requirement: Usage ideas cards
A página SHALL exibir cards de ideias de uso do MCP, cada um com título, descrição e um pedido pronto com botão **Copiar pedido**. Ideias que dependem de tools que o MCP ainda não expõe (como importar o extrato da B3) MUST aparecer marcadas "em breve", sem botão de copiar. O card da B3 MUST orientar o titular a baixar o próprio extrato, MUST NOT pedir credenciais da B3 e MUST informar que o app não tem vínculo com a B3.

#### Scenario: Copiar um pedido
- **WHEN** o titular clica em Copiar pedido num card
- **THEN** o texto do pedido é copiado e o botão indica "Copiado"

#### Scenario: Ideia ainda indisponível
- **WHEN** a página exibe o card de importar o extrato da B3
- **THEN** ele aparece como "em breve", sem botão de copiar, com o aviso de nunca passar a senha da B3 ao agente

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
