# Fundação técnica do controle de gastos e verbas

## Problem Statement

Como construir um sistema pessoal de verbas reservadas, acessível pela web e pelo celular, que incentive o registro diário de gastos e possa crescer para múltiplos usuários sem tornar uma VPS compartilhada cara ou difícil de operar?

## Resultado confirmado

- Registrar gastos manualmente e com pouco esforço.
- Distribuir uma renda mensal fixa e alterável entre verbas cuja soma-base nunca exceda a renda.
- Acumular para o mês seguinte o saldo não alocado da renda e o saldo das
  verbas que acumulam (`GOAL`, `SAVINGS_TARGET`, `ANNUAL_EXPENSE`). Limite de
  gasto e compromisso fixo reiniciam no valor-base a cada mês (ADR-0022).
- Manter dinheiro não alocado separado das verbas.
- Permitir saldo negativo com alerta, sem impedir o registro de um gasto real.
- Avaliar verbas como limite de gasto, meta de aporte ou compromisso fixo.
- Acompanhar uma viagem em verba própria, com planejamento opcional, uma moeda
  escolhida pela pessoa e nenhum vínculo com a renda mensal
  ([ADR-0056](../decisions/0056-moeda-por-verba-e-verba-de-viagem.md)).
- Permitir verbas compartilhadas: participantes visualizam e registram gastos; somente o criador abastece, convida, remove e encerra.
- Manter histórico das movimentações e autoria de seu lançamento.

## Experiência por canal

- **Mobile:** lançamento rápido, saldos, alertas, notificações e histórico.
- **Web:** configuração, histórico completo e relatórios.
- **Desktop (Tauri):** janela própria no computador para lançamento rápido por
  teclado (atalho de janela e atalho global de SO), ícone na bandeja, autostart
  opcional, visão geral do mês e lista de verbas (ADR-0029; Linux validável).
- **MCP (stdio):** consulta e registro por agentes de IA (ADR-023).
- **Backend:** fonte única das regras, autorizações e notificações.

## Direção recomendada e confirmada

Monorepo com aplicações separadas e um backend em monólito modular:

- Java 25 LTS, Spring Boot 4.1 e Spring Modulith 2.1 no backend.
- TypeScript, React 19 e Next.js 16 Active LTS na web.
- Kotlin 2.4 e Compose Multiplatform 1.12 no aplicativo Android/iOS.
- Tauri 2 com Vite, React 19 e TypeScript no cliente desktop; o HTTP
  autenticado sai do processo Rust e o refresh fica no cofre do sistema
  operacional (ADR-0029). Linux é o alvo validável.
- PostgreSQL 18 como banco relacional.
- Valores monetários em `BigDecimal` com duas casas, persistidos como
  `NUMERIC(19,2)` e expostos como strings decimais no JSON; tipos primitivos
  numéricos não representam dinheiro.
- Autenticação própria no módulo `identity`, por e-mail e senha, com access JWT
  curto e refresh opaco rotativo.
- REST e OpenAPI como contrato entre clientes e API.
- Flyway para migrações.
- Docker Compose para desenvolvimento e deploy inicial.
- O primeiro deploy validou a entrega de contêineres. A etapa posterior usa
  Nginx central na VPS, HTTPS por subdomínio e serviços Docker em loopback,
  conforme o ADR-012.

O backend é um único processo implantável, separado internamente nos módulos `identity`, `income`, `envelopes`, `ledger`, `sharing`, `notifications`, `audit`, `privacy`, `reporting` e `investments`. O módulo `investments` (carteira de ações B3 e CDB) é isolado do orçamento ([ADR-0034](../decisions/0034-modulo-de-investimentos.md)); a cotação das ações vem da brapi.dev, com a cadência e o orçamento de requisições do [ADR-0035](../decisions/0035-provedor-de-cotacao-de-acoes.md).

## Por que esta direção

Ela aproveita a experiência existente em Spring, React e Kotlin, mantém os clientes adequados a cada plataforma e concentra as regras financeiras em uma API transacional. Spring Modulith fornece limites verificáveis entre módulos sem o custo de microserviços. Compose Multiplatform está estável para Android e iOS, mas o alvo iOS não poderá ser compilado neste ambiente por ausência de macOS/Xcode. Pelo mesmo critério, o cliente desktop é validado em Linux; Windows e macOS permanecem no projeto Tauri sem afirmação de build testado.

## Premissas a validar

Ciclo de evidência mínima: issue #37 / OPP-009 — protocolo e templates em
[`validacao-premissas/`](validacao-premissas/README.md). Status detalhado em
[`validacao-premissas/sintese.md`](validacao-premissas/sintese.md).

| Premissa | Status | Onde registrar evidência |
|---|---|---|
| O lançamento manual é rápido o suficiente para virar hábito diário. | ainda aberta | [`diario.md`](validacao-premissas/diario.md) |
| O modelo de dinheiro reservado e acumulável é compreendido sem explicação extensa. | ainda aberta | [`diario.md`](validacao-premissas/diario.md) |
| O controle de uma verba compartilhada pelo criador atende ao uso real. | ainda aberta | [`entrevistas/`](validacao-premissas/entrevistas/) |
| A VPS mantém folga de memória e CPU com API, web e PostgreSQL junto dos demais projetos. | ainda aberta | [`sintese.md`](validacao-premissas/sintese.md) (medição operacional) |
| Haverá acesso futuro a macOS/Xcode antes de declarar suporte de produção ao iOS. | ainda aberta | [`sintese.md`](validacao-premissas/sintese.md) (sem Mac neste ambiente hoje) |

Não marque como validada/rejeitada sem preencher a síntese. Amostra pequena é
indicativa, não estatística.

## Escopo do primeiro corte vertical

1. Autenticar um usuário.
2. Configurar renda mensal.
3. Criar verbas e valores-base.
4. Validar que a soma-base não ultrapassa a renda.
5. Distribuir a renda e calcular o valor não alocado.
6. Registrar um gasto, inclusive acima do saldo.
7. Consultar saldo e alerta de verba negativa.

## Não faremos agora

- Microserviços, Kubernetes, Kafka ou Redis.
- Integração automática com bancos.
- Controle de contas bancárias, cartões, faturas ou dinheiro físico.
- Sincronização offline completa.
- Conversão entre moedas ou mais de uma moeda na mesma verba. Tudo é em BRL,
  menos a verba de viagem, que tem uma moeda própria (ADR-0056).
- Build ou publicação iOS sem macOS/Xcode.
- Plataforma pesada de observabilidade.
- Keycloak no runtime atual; uma adoção futura exige novo ADR.

## Privacidade e LGPD

Privacidade é requisito transversal: minimização, autorização por recurso, trilha de auditoria, retenção explícita, exportação/correção/exclusão, canal do titular, backups protegidos e procedimento de incidentes. A implementação técnica não substitui revisão jurídica antes de uma abertura pública.

## Questões abertas que não bloqueiam o esqueleto

- Nome público do produto.
- Domínio e provedor de e-mail transacional.
- Projeto Firebase/APNs para notificações remotas nativas. A web usa Web Push
  padrão, e Android/desktop usam lembrete local ([ADR-0033](../decisions/0033-notificacoes-web-push-e-lembrete-local.md)).
- Acesso futuro a macOS e conta Apple Developer.
