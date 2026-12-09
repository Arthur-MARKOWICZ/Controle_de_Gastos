# uncategorized-envelope Specification

## Purpose

Garante a cada usuário uma verba de sistema "Sem categoria" para registrar gastos sem escolher uma verba, preservando as regras de autorização e os agregados existentes.

## Requirements

### Requirement: Verba de sistema criada sob demanda
O sistema SHALL devolver, para a pessoa autenticada, sua verba "Sem categoria", criando-a na primeira chamada. Chamadas repetidas MUST devolver a mesma verba, mesmo sob concorrência.

#### Scenario: Primeira chamada cria a verba
- **GIVEN** a pessoa autenticada ainda não tem verba "Sem categoria"
- **WHEN** ela pede sua verba "Sem categoria"
- **THEN** a API cria uma verba de propósito `LIMIT` com base `"0.00"` e a devolve
- **AND** a pessoa é a proprietária

#### Scenario: Chamadas repetidas ou simultâneas
- **GIVEN** a pessoa já tem a verba "Sem categoria" ou envia duas chamadas ao mesmo tempo
- **WHEN** a API processa as chamadas
- **THEN** todas devolvem o mesmo identificador
- **AND** existe uma única verba "Sem categoria" por pessoa

#### Scenario: Verba não é compartilhada entre pessoas
- **GIVEN** duas pessoas distintas
- **WHEN** cada uma pede sua verba "Sem categoria"
- **THEN** recebem identificadores diferentes
- **AND** terceiros não veem nem leem a verba de outra pessoa

### Requirement: Gasto na verba de sistema
Um gasto na verba "Sem categoria" SHALL ser registrado pelo mesmo endpoint de lançamentos das demais verbas, com valor em string decimal de duas casas, e MUST aparecer no histórico e na pesquisa.

#### Scenario: Registro de gasto sem categoria
- **GIVEN** a pessoa tem a verba "Sem categoria"
- **WHEN** ela registra gasto de `"12.50"` nessa verba
- **THEN** o lançamento `EXPENSE` é criado e o saldo da verba fica `"-12.50"`
- **AND** o gasto aparece no histórico

#### Scenario: Terceiro não registra
- **GIVEN** a verba "Sem categoria" pertence a outra pessoa
- **WHEN** um terceiro tenta registrar gasto nela
- **THEN** a API recusa como verba inexistente

### Requirement: Verba de sistema imutável
A verba "Sem categoria" MUST NOT ser renomeada, ter propósito ou valores alterados, ser arquivada nem receber participantes.

#### Scenario: Tentativa de arquivar
- **GIVEN** a pessoa é proprietária da verba "Sem categoria"
- **WHEN** ela tenta arquivá-la
- **THEN** a API recusa com erro de regra de negócio
- **AND** a verba continua ativa

#### Scenario: Tentativa de editar ou compartilhar
- **WHEN** a pessoa tenta renomear, alterar valores ou adicionar participante
- **THEN** a API recusa e nada muda

### Requirement: Sem alerta de limite estourado
Gastos na verba "Sem categoria" SHALL NOT gerar alertas de limite estourado nem de proximidade do limite, porque a base é `"0.00"` por definição.

#### Scenario: Gasto não notifica
- **GIVEN** a pessoa tem alertas de limite habilitados
- **WHEN** registra gasto na verba "Sem categoria"
- **THEN** nenhum alerta de limite é criado para essa verba

### Requirement: Reclassificação posterior
A pessoa SHALL poder mover um gasto da verba "Sem categoria" para outra verba onde possa gastar, pela edição de lançamento existente.

#### Scenario: Mover para verba real
- **GIVEN** um gasto de `"30.00"` em "Sem categoria" e a verba "Mercado" da mesma pessoa
- **WHEN** ela edita o lançamento escolhendo "Mercado"
- **THEN** o saldo de "Sem categoria" volta a `"0.00"`
- **AND** o saldo de "Mercado" diminui `"30.00"`
