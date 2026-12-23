# ledger/statement-import Specification

## Purpose

Permite que a pessoa traga gastos de um extrato bancário ou fatura de cartão (OFX ou CSV), revisando antes de gravar, sem duplicar lançamentos e sem que o arquivo seja guardado.

## Requirements

### Requirement: Arquivo aceito e validado
O sistema SHALL aceitar arquivo OFX (SGML 1.x ou XML 2.x) ou CSV de no máximo 512 KB e 1.000 transações, em UTF-8 ou Windows-1252, informado como extrato (`STATEMENT`) ou fatura (`CARD`). Arquivo fora dos limites ou ilegível MUST ser recusado por inteiro, sem gravar nada.

#### Scenario: Arquivo grande demais
- **WHEN** a pessoa envia um arquivo acima de 512 KB ou com mais de 1.000 transações
- **THEN** a API recusa com erro que informa o limite

#### Scenario: Formato não reconhecido
- **WHEN** o arquivo não é OFX nem CSV com colunas de data, descrição e valor reconhecíveis, ou não tem transação alguma
- **THEN** a API recusa sem expor o conteúdo do arquivo na resposta

#### Scenario: Sem autenticação
- **WHEN** um pedido de importação chega sem sessão válida
- **THEN** a API recusa

### Requirement: Leitura das transações
O sistema SHALL ler data, descrição e valor de cada transação sem arredondar. Em OFX e em CSV de extrato, saída é valor negativo; em CSV de fatura, compra é valor positivo. Linha inválida MUST aparecer na pré-visualização como rejeitada, com o motivo, sem impedir as demais.

#### Scenario: CSV brasileiro
- **WHEN** um CSV separado por `;` traz `05/12/2026;Mercado;-1.234,56` em um extrato
- **THEN** a linha é um gasto de `"1234.56"` em 2026-12-05

#### Scenario: Compra em fatura
- **WHEN** um CSV de fatura traz valor `45.90`
- **THEN** a linha é um gasto de `"45.90"`

#### Scenario: Crédito é ignorado
- **WHEN** a linha é uma entrada (salário, estorno, pagamento da fatura)
- **THEN** ela aparece como ignorada e não pode ser confirmada

#### Scenario: Linha inválida
- **WHEN** a linha tem valor com mais de duas casas, valor zero, data ilegível ou data além de amanhã em `America/Sao_Paulo`
- **THEN** ela aparece como rejeitada com o motivo

### Requirement: Pré-visualização sem gravação
O sistema SHALL devolver todas as transações lidas, com verba sugerida e situação (nova, já importada, possível duplicata, ignorada ou rejeitada), sem criar lançamento nem registro do envio. A única gravação permitida é a criação sob demanda da verba "Sem categoria".

#### Scenario: Só pré-visualizar
- **WHEN** a pessoa envia um arquivo e não confirma
- **THEN** saldos e histórico permanecem iguais

### Requirement: Arquivo não é guardado
O sistema MUST processar o arquivo apenas durante o pedido, sem persisti-lo, e MUST NOT registrar em log nome do arquivo, descrições ou valores.

#### Scenario: Depois da resposta
- **WHEN** a pré-visualização termina, com sucesso ou erro
- **THEN** não resta cópia do arquivo no servidor

### Requirement: Verba sugerida pelo histórico
O sistema SHALL sugerir, para cada gasto, a verba própria e ativa mais usada pela pessoa em gastos ativos dos últimos 365 dias com a mesma descrição, ignorando maiúsculas, acentos, números e espaços repetidos; empate vai para a mais recente. Sem correspondência, sugere "Sem categoria".

#### Scenario: Descrição já vista
- **WHEN** a pessoa já lançou "MERCADO X 0412" na verba Alimentação e importa "Mercado X 0599"
- **THEN** a sugestão é Alimentação

#### Scenario: Descrição nova
- **WHEN** não há gasto anterior com a descrição
- **THEN** a sugestão é "Sem categoria"

#### Scenario: Histórico alheio
- **WHEN** outra pessoa usou a mesma descrição em uma verba dela
- **THEN** isso não influencia a sugestão

### Requirement: Confirmação cria os gastos escolhidos
O sistema SHALL criar um `EXPENSE` por linha confirmada, na verba escolhida, de forma atômica: ou todas as linhas são gravadas ou nenhuma. A descrição MUST ser cortada em 140 caracteres. Valores trafegam como string decimal de duas casas.

#### Scenario: Confirmar parte das linhas
- **WHEN** a pessoa confirma 8 de 10 linhas, trocando a verba de uma
- **THEN** 8 gastos são criados nas verbas escolhidas e a resposta informa a quantidade criada

#### Scenario: Uma linha inválida
- **WHEN** alguma linha confirmada tem valor, data ou verba inválidos
- **THEN** a API recusa e nenhum gasto é criado

### Requirement: Somente verbas próprias
A importação MUST aceitar apenas verbas ativas das quais a pessoa autenticada é proprietária.

#### Scenario: Participante de verba compartilhada
- **WHEN** um participante confirma uma linha na verba de outra pessoa
- **THEN** a API recusa e nada é gravado

#### Scenario: Terceiro
- **WHEN** um terceiro informa o identificador de uma verba alheia
- **THEN** a API responde como verba inexistente

### Requirement: Reimportação não duplica
O sistema SHALL identificar cada transação de forma estável (identificador do banco no OFX; data, valor, descrição e ordem entre repetidas no CSV) e MUST NOT criar duas vezes a mesma transação para a mesma pessoa, inclusive quando o gasto importado foi excluído ou movido.

#### Scenario: Mesmo arquivo duas vezes
- **WHEN** a pessoa confirma um arquivo e o envia novamente
- **THEN** as linhas aparecem como já importadas e confirmá-las não cria lançamento

#### Scenario: Compras iguais no mesmo dia
- **WHEN** o arquivo traz duas compras idênticas na mesma data
- **THEN** as duas são importadas uma vez cada

#### Scenario: Confirmações simultâneas
- **WHEN** a mesma confirmação é enviada duas vezes ao mesmo tempo
- **THEN** cada transação é gravada no máximo uma vez

#### Scenario: Pessoas diferentes
- **WHEN** duas pessoas importam transações idênticas
- **THEN** cada uma recebe seus próprios lançamentos

### Requirement: Possível duplicata de lançamento manual
O sistema SHALL marcar como possível duplicata a linha com mesma data e valor de um gasto ativo da pessoa que não veio de importação; a confirmação dessa linha continua permitida.

#### Scenario: Já lançado à mão
- **WHEN** há um gasto manual de `"30.00"` em 2026-12-01 e o arquivo traz o mesmo
- **THEN** a linha é marcada como possível duplicata
