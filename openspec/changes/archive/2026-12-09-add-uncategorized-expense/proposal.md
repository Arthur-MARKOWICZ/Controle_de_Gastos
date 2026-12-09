# Proposal

## Why

Hoje todo gasto exige uma verba (`envelope_id NOT NULL`). Quem só quer anotar um gasto rápido, ou ainda não criou nenhuma verba, fica bloqueado: a folha do Android responde "crie uma verba antes". A issue #114 pede para poder lançar gasto sem categoria.

## What Changes

- Cada usuário passa a ter, sob demanda, uma verba de sistema chamada "Sem categoria" (propósito `LIMIT`, base `"0.00"`), criada na primeira vez que ela é pedida.
- Novo endpoint idempotente devolve (criando se preciso) essa verba; o lançamento de gasto continua pelo endpoint atual de `entries`, sem mudança de contrato.
- A verba de sistema não pode ser renomeada, arquivada nem receber participantes; não dispara alertas de limite estourado.
- A folha "Novo gasto" do Android oferece "Sem categoria" como escolha sempre disponível, inclusive quando não há nenhuma outra verba.
- Reclassificar depois usa a edição de lançamento que já existe (mover para outra verba); nada novo a construir.
- `envelope_id` segue `NOT NULL`; nenhuma agregação existente muda.

## Capabilities

### New Capabilities
- `envelopes/uncategorized-envelope`: verba de sistema "Sem categoria" por usuário, criação idempotente, imutabilidade e regras de visibilidade e alerta.

### Modified Capabilities
- `ui-mobile/lancamento-rapido`: a folha passa a oferecer "Sem categoria" e deixa de bloquear quando não há verba de gasto.

## Impact

- Backend: coluna `system_kind` em `envelope` (migração V25, índice único parcial `(owner_id, system_kind)`), `EnvelopeService`, `EnvelopeController`, listener de alertas do módulo `notifications`.
- Android: folha de lançamento e cliente da API (contrato OpenAPI regenerado).
- ADRs: nenhum contradito. Relacionados: 0007 (gastos, registro e saldo), 0015 e 0016 (propósitos de verba), 0026 (compartilhamento assimétrico).

## Fora do escopo

- Web e desktop: não ganham atalho "Sem categoria". A verba aparece normalmente nas listas e pode ser escolhida como qualquer outra.
- MCP: sem ferramenta nova.
- Fila de "pendentes de classificação", sugestão automática de categoria e relatório específico.
- Gastos recorrentes sem verba.
- Comportamento do fechamento do mês para a verba de sistema (a change de fechamento ainda não está em `main`; revisar quando entrar).
