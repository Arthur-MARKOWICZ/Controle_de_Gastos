# Registro de Decisões Estratégicas (Decision Log) — Controle de Gastos

> **Data inicial:** 24/12/2026  
> **Participantes:** Agente 3 (Product Owner) e Agente 4 (Analista de Mercado)  
> **Regra:** Toda decisão futura que contrariar um registro abaixo deve adicionar uma nova entrada explicando o motivo e as novas evidências.

---

## DEC-001 — Congelamento temporário de novas features de domínio até validação com usuários reais
- **Data:** 24/12/2026
- **Status:** Recomendada (aguardando validação do proprietário)
- **Contexto:** O repositório acumulou 12 módulos backend, 43 migrações Flyway, 51 ADRs e 5 clientes (Web, Android, iOS não validado, Desktop, MCP), mas `docs/ideas/validacao-premissas/sintese.md` comprova zero entrevistas concluídas e todas as 4 premissas fundamentais ainda abertas.
- **Alternativas consideradas:**
  1. Continuar implementando issues de domínio (#156, #175, Open Finance, WhatsApp) antes de lançar.
  2. Congelar features de domínio por 60 dias e focar 100% em prontidão de produção, landing page, onboarding e piloto com 15–30 usuários reais.
- **Posição do PO:** Forte defesa da Alternativa 2. Mais código sem usuários aumenta custo de manutenção e carga cognitiva sem reduzir risco de produto.
- **Posição do Analista de Mercado:** Concorda integralmente. Sem evidência de disposição a pagar e retenção, qualquer novo recurso é aposta cega.
- **Decisão recomendada:** **Alternativa 2** — congelar novas features de domínio até concluir o piloto de 30 dias e validar retenção/preço.

---

## DEC-002 — Posicionamento principal (Casais e Verbas Acumuláveis) vs. Complexidade do Escopo Atual *(Divergência PO × Analista)*
- **Data:** 24/12/2026
- **Status:** Recomendada (consenso construído após divergência)
- **Contexto:** O produto hoje abrange orçamento por verbas, compartilhamento avançado, carteira de investimentos completa, perfil MEI/DAS, relatórios IR e servidor MCP.
- **Argumento do Analista de Mercado:** Os dados de mercado no Brasil (dez/2026) mostram que "controle de gastos individual" está esmagado por bancos gratuitos (Nubank/Itaú) e apps de R$ 99,90/ano (Mobills, Minhas Finanças). A maior brecha mal atendida com alto ticket e menor churn é **Casais e Famílias** (Optio Casal cobra R$ 599,90/ano; Organizze cobra R$ 358,80/ano por pessoa; YNAB/Monarch cobram US$ 99–109/ano nos EUA). Defendeu posicionar o app de forma agressiva como *"o app de verbas para casais"*.
- **Argumento do PO (Discordância):** Alertou que o produto atual tem **18 páginas na web** (incluindo Carteira de FIIs/Tesouro, DAS MEI e Agentes MCP). Se um casal comum entrar esperando simplicidade e der de cara com um menu cheio de jargões de investimentos e contabilidade MEI, a taxa de abandono no Dia 1 será altíssima. Além disso, descartar totalmente o público individual/MEI desperdiça código já pronto e testado.
- **Decisão recomendada (Síntese):** Adotar **posicionamento principal em Verbas Acumuláveis para Casais e Organizadores Individuais**, mas **implementar ativação progressiva de módulos (progressive disclosure)** no onboarding: Carteira de Investimentos, Perfil MEI e Agentes MCP começam **ocultos** por padrão no menu e podem ser ativados em 1 clique nas Configurações (ou selecionando o perfil no onboarding).

---

## DEC-003 — Open Finance (Pluggy/Belvo) adiado para a Etapa 4 *(Divergência PO × Analista)*
- **Data:** 24/12/2026
- **Status:** Recomendada
- **Contexto:** Issue #146 prevê Etapa 2 com Open Finance. O Open Finance Brasil atingiu 288,2 milhões de consentimentos ativos em out/2026 e 12 concorrentes BR já o oferecem.
- **Argumento do Analista de Mercado:** Sem Open Finance, o produto pode perder conversão de usuários que consideram sincronização automática obrigatória, especialmente com o Mobills cobrando R$ 99,90/ano já com integração. Sugeriu estudar entrada antecipada com Pluggy/Belvo.
- **Argumento do PO (Discordância):** Dados do Reclame Aqui mostram que **falhas de sincronização bancária são a causa #1 de ódio, churn e pedidos de reembolso** no Mobills e Organizze. Para um desenvolvedor solo, Open Finance traz custo variável por conexão, complexidade regulatória/LGPD e avalanche de suporte técnico quando algum banco muda o layout/API. Além disso, o produto já possui importação OFX/CSV com deduplicação + ditado por voz + lançamento em 1 toque.
- **Decisão recomendada (Síntese):** **Não construir Open Finance nas Etapas 1, 2 e 3.** Transformar a ausência de conexão bancária em **posicionamento positivo de privacidade e controle intencional** (como o YNAB fez por anos), polir a importação OFX/CSV dos 6 maiores bancos brasileiros e rodar um *fake door* ético na tela `/gastos/importar` para medir se ≥30% dos usuários pagariam +R$ 15/mês por um add-on futuro na Etapa 4.

---

## DEC-004 — Estrutura de Preços e Paywall: Trial 30 dias sem cartão + Freemium Individual + Planos Pessoal (R$ 119,90/ano) e Casal (R$ 179,90/ano) *(Divergência PO × Analista)*
- **Data:** 24/12/2026
- **Status:** Recomendada (a validar no piloto via Van Westendorp)
- **Contexto:** Issue #153 estima R$ 9–19/mês e ADR-0043 criou `PremiumAccess` liberando tudo por enquanto.
- **Argumento do Analista de Mercado:** Sugeriu paywall firme já a partir de recursos avançados e ancoragem em dois tiers: **Pessoal Pro (R$ 14,90/mês ou R$ 119,90/ano)** e **Casal/Família (R$ 22,90/mês ou R$ 179,90/ano)**, evitando guerra de preços nos R$ 99/ano e ficando muito abaixo de Organizze (R$ 358,80/ano) e Optio Casal (R$ 599,90/ano).
- **Argumento do PO (Discordância):** Alertou que bloquear recursos de hábito no dia 1 impede o usuário de vivenciar o **Ritual de Fechamento do Mês** (maior gerador de valor percebido do produto). Também exigiu que recorrências básicas, leitura do histórico e exportação LGPD nunca sejam bloqueadas após cancelamento.
- **Decisão recomendada (Síntese):** **30 dias de trial completo sem cartão** (cobrindo 1 fechamento mensal inteiro) → queda suave para **Plano Gratuito individual** (até 5 verbas, lançamentos e recorrências básicas livres, dados sempre exportáveis) → upgrade para **Pessoal Pro (R$ 119,90/ano)** ou **Casal/Família até 4 contas (R$ 179,90/ano)** via checkout web (Stripe/Mercado Pago/Asaas).

---

## DEC-005 — Priorização de Canais Suportados em Produção (Web + PWA iOS + Android)
- **Data:** 24/12/2026
- **Status:** Recomendada
- **Contexto:** O monorepo contém 5 clientes (Web Next.js, Android KMP, iOS KMP não validado, Desktop Tauri, MCP).
- **Alternativas consideradas:**
  1. Tentar lançar e dar suporte oficial aos 5 clientes simultaneamente.
  2. Definir **Web (+ PWA otimizado para Safari iOS) e Android** como canais oficiais de produção; manter Desktop Tauri e MCP como "Beta/Avançado" e adiar iOS nativo para a Etapa 4.
- **Decisão recomendada:** **Alternativa 2.** Garante atendimento a casais mistos (Android + iPhone) com esforço sustentável para operação enxuta, evitando paralisia de manutenção.

---

## DEC-006 — Cobrança Inicial Exclusivamente via Web (Adiar Google Play Billing)
- **Data:** 24/12/2026
- **Status:** Recomendada
- **Contexto:** Google Play Billing retém 15–30% da receita e exige manutenção de um segundo motor de assinaturas/webhooks.
- **Decisão recomendada:** Iniciar cobrança apenas pela web (Pix + Cartão parcelado via Stripe/Mercado Pago/Asaas), seguindo prática comum de concorrentes brasileiros (ex.: Mobills e Organizze oferecem melhores condições/parcelamento na web). Avaliar Google Play Billing apenas se exigido por políticas da loja ao escalar o app na Play Store.
