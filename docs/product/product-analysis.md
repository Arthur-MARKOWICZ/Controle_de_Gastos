# Análise de Produto — Controle de Gastos

> **Data da auditoria:** 24/12/2026  
> **Repositório auditado:** `Arthur-MARKOWICZ/Controle_de_Gastos` (branch padrão: `main`, commit `7241e6c`)  
> **Responsável:** Agente 3 — Product Owner (PO) | Controle de Gastos  
> **Nota metodológica:** Esta análise baseia-se exclusivamente na leitura direta do código-fonte, ADRs, migrações de banco de dados, workflows de CI/CD, issues e documentação do repositório. Onde não houve evidência executada em ambiente de produção ou com usuários reais, o item é classificado explicitamente como **Não verificado**.

---

## 1. Resumo Executivo e Diagnóstico Crítico

**Fato verificado:** O `Controle_de_Gastos` é tecnicamente um sistema muito acima da média de projetos individuais. Possui arquitetura de monólito modular (Spring Modulith 2.1.1 sobre Java 25 e Spring Boot 4.1.1), banco PostgreSQL 18 com 43 migrações Flyway, 12 módulos de domínio, 412 arquivos de teste automatizado (`backend: 194`, `web: 105`, `mobile: 75`, `desktop: 27`, `mcp: 11`), 51 ADRs documentados, autenticação própria com Argon2id, MFA TOTP cifrado com AES-256-GCM e 5 interfaces clientes (Web Next.js, Mobile KMP/Android, Desktop Tauri/Rust, Servidor MCP stdio e API REST).

**Interpretação crítica (PO):** O principal risco do projeto hoje **não é falta de código — é excesso de escopo antes de validação com usuários reais**. O arquivo `docs/ideas/validacao-premissas/sintese.md` comprova que **todas as 4 premissas fundamentais** (hábito diário de lançamento manual, compreensão do modelo de verbas, demanda quantitativa por verbas compartilhadas assimétricas e folga operacional da VPS) permanecem com status `ainda aberta`, sem entrevistas preenchidas nem diário de 14 dias concluído. Ainda assim, o repositório já implementou carteira completa de investimentos (ações, FIIs, Tesouro, LCI/LCA, CDB indexado ao CDI, poupança, proventos), perfil MEI/autônomo com controle de DAS, relatórios de apoio ao IR em PDF/XLSX, cliente desktop Tauri e servidor MCP com pareamento de agentes de IA.

O produto corre risco sério de sofrer da síndrome de **"canivete suíço sem ponta"**: complexo demais para iniciantes em controle financeiro, sem landing page para explicar sua proposta e sem validação empírica de qual subconjunto de funcionalidades gera retenção e disposição de pagamento.

---

## 2. Estado Real das Funcionalidades (Auditoria do Código)

### 2.1. Implementadas (verificadas no código e com testes automatizados no repositório)
*Nota: "Implementada" indica presença de código, migrações e testes no repositório; a execução bem-sucedida em produção com carga real permanece **Não verificada** nesta auditoria estática.*

1. **Identidade, Autenticação e Segurança (`identity`):**
   - Cadastro e login próprio por e-mail/senha com hash Argon2id (BouncyCastle), JWT HS256 (15 min), refresh opaco rotativo (30 dias de ociosidade / 365 dias máximo) com validação em banco e revogação imediata.
   - MFA por TOTP com QR Code (ZXing), segredo cifrado em AES-256-GCM e 10 recovery codes hasheados (ADR-0019, V10).
   - Login social Google e GitHub com handoff mobile OAuth (ADR-0020, V11, V12).
   - Recuperação de senha via token 256-bit por e-mail SMTP (ADR-0018, V9).
   - Rate limiting com identificadores HMAC sem persistir e-mail ou IP em claro.
2. **Núcleo de Verbas Acumuláveis e Renda (`envelopes`, `income`, `ledger`):**
   - Modelo de **verbas acumuláveis** (envelope budgeting) com classificação de alocação patrimonial (ADR-0028, V16), metas de acumulação com prazo e reset (ADR-0015, ADR-0017, ADR-0042, V7, V29, V33).
   - Renda mensal e rendas extras por competência (ADR-0006, ADR-0038, V2, V26).
   - Lançamentos com exclusão lógica (V6), auditoria detalhada de revisões no ledger (ADR-0027, V15), busca textual com `pg_trgm` (ADR-0032, V18), linha do tempo/histórico com filtros e resumos.
   - Lançamentos recorrentes com confirmação (ADR-0031, V17), gastos anuais com provisão por vencimento (ADR-0016, V8) e ritual de fechamento do mês (ADR-0036, V25).
   - Assinaturas, sugestões automáticas de assinaturas sobre 6 meses, calendário de contas a pagar e alertas de reajuste/vencimento (ADR-0043, V34).
   - Simulação "e se?" com projeção de saldo (ADR-0042).
   - Importação de extrato e fatura via arquivos OFX e CSV com detecção de duplicados por fingerprint (ADR-0044, V35, página `/gastos/importar`).
   - Lançamento rápido em 1 toque, nota na home (`V27`), ditado de gasto por voz, cópia de dados e widget de saldo no Android (ADR-0050, PR #174).
3. **Verbas Compartilhadas Assimétricas (`sharing`):**
   - Compartilhamento assimétrico com papéis/perfis, divisão proporcional à renda, acerto de contas e fluxo de aprovação de despesas (ADR-0026, ADR-0041, V32).
4. **Carteira de Investimentos (`investments`):**
   - Ações, FIIs, CDB pós-fixado indexado ao CDI com série diária do BCB (ADR-0039, V30), LCI/LCA, Tesouro, poupança, proventos, snapshots mensais e importação da carteira por planilha-modelo na web e Android (ADR-0047, ADR-0051, V22–V24, V42–V47, PR #177).
   - Cotações de ações atualizadas 1x/dia via Bolsai com fallback na Brapi (ADR-0051, PR #176).
5. **Perfil MEI / Autônomo (`business`):**
   - Separação de contexto PF/PJ, acompanhamento de limite anual de faturamento MEI com alerta e controle de guia DAS (ADR-0049, V48, PR #172).
6. **Relatórios e Exportação (`reporting`):**
   - Relatórios financeiros por período e relatório de apoio ao Imposto de Renda lendo investimentos, exportáveis em PDF (OpenPDF) e XLSX (Apache POI) (ADR-0014, ADR-0048, PR #171, #173).
7. **Notificações e Alertas (`notifications`):**
   - Alertas in-app persistentes, preferências por tipo, Web Push e lembrete local (ADR-0033, V14, V19–V21).
8. **Privacidade e Direitos do Titular LGPD (`privacy`):**
   - Página pública `/privacidade`, exportação autenticada dos dados do titular e exclusão de conta com tratamento de FKs de autoria (ADR-0003, ADR-0023, `TitularRightsController`).
9. **Agentes de IA via MCP (`mcp`):**
   - Servidor MCP stdio com pareamento por código aprovado na tela web (`/conta/agentes`), leitura e escrita com confirmação explícita e permissão por agente (ADR-0023, ADR-0040, ADR-0046, V31, V41).

### 2.2. Parcialmente Implementadas
1. **Controle de Acesso Premium / Monetização:** Existe a interface `identity.application.PremiumAccess` e testes de integração `PremiumDeniedApiIntegrationTest` em 4 módulos (`business`, `investments`, `ledger/subscriptions`, `reporting`), mas a implementação atual **libera todas as contas** (ADR-0043). Não há entidade de plano/assinatura, checkout, webhooks ou portal do assinante.
2. **Importação Bancária (Issue #146):** Etapa 1 (OFX/CSV) foi entregue (PR #168), mas a issue #146 permanece aberta porque a Etapa 2 (Open Finance via Pluggy/Belvo) não foi iniciada nem decidida.
3. **Carteira de Investimentos (Issues #156 e #175):** Falta separar visualmente ações, FIIs e Fiagros (#156) e calcular indicadores no backend como rendimento, vendas e preço-teto (#175).
4. **Cliente Mobile iOS:** Código compartilhado KMP existe em `mobile/shared`, mas o alvo iOS é explicitamente declarado no `README.md` como **não validado** (ausência de macOS/Xcode).
5. **Cliente Desktop (Tauri):** Webview e crate de sessão possuem testes, mas o shell nativo Tauri (`desktop/src-tauri`) não entra no `make desktop-check` por dependência de WebKitGTK e não há pipeline de empacotamento/assinatura para Windows/macOS.
6. **Observabilidade:** O backend inclui `spring-boot-starter-actuator` e `micrometer-registry-prometheus`, mas não há dashboards, coleta externa, rastreamento de exceções (ex.: Sentry) ou alertas operacionais configurados no repositório.

### 2.3. Planejadas (em issues abertas ou ADRs)
- **Plano pago / cobrança real** (Issue #153 — Stripe/Mercado Pago na web, Google Play Billing no Android).
- **Open Finance** (Issue #146, Etapa 2 — condicionada a avaliação de custo/LGPD e novo ADR).
- **Indicadores calculados da Carteira** (Issue #175) e **divisão Ações/FIIs/Fiagros** (Issue #156).
- **Lançamento via WhatsApp** (explicitamente listado como "Adiado" na Issue #153).

### 2.4. Inexistentes (lacunas críticas para produto comercial)
- **Landing page pública e página de preços** (`/` redireciona/exibe tela de login via `ProtectedPage`).
- **Termos de Uso** (não há rota `/termos` nem documento legal de isenção de responsabilidade financeira/tributária).
- **Onboarding guiado** explicando o conceito de "verbas acumuláveis" e configurando a primeira renda + 3 verbas em menos de 2 minutos.
- **Verificação de e-mail no cadastro** (confirmado no `README.md`: "O cadastro não verifica o e-mail imediatamente").
- **Infraestrutura de billing/assinaturas, notas fiscais e gestão de churn/cancelamento**.
- **Central de ajuda / suporte estruturado** e e-mail institucional (hoje o contato LGPD usa Gmail pessoal).
- **Analytics de produto** (funil de ativação, retenção D1/D7/D30, adoção por módulo) com respeito à privacidade.
- **Backup automatizado off-site do PostgreSQL e teste de restauração** no repositório.
- **Licença de software** (`license: null` em repositório público).

---

## 3. Produto, Proposta de Valor e Público-Alvo

### 3.1. Qual problema resolve?
Resolve dois problemas reais, mas atualmente misturados:
1. **Planejamento intencional de orçamento (Envelope Budgeting):** Em vez de apenas olhar para trás ("onde gastei meu dinheiro?"), permite reservar a renda em **verbas acumuláveis**, prever gastos anuais (IPVA, IPTU, seguros), fechar o mês conscientemente e simular cenários "e se?".
2. **Gestão financeira compartilhada sem perder autonomia:** Permite que casais ou famílias compartilhem verbas específicas com **papéis assimétricos**, divisão proporcional à renda, aprovação de gastos e acerto de contas.

*Problema secundário incorporado posteriormente:* Controle de carteira de investimentos e controle fiscal básico de MEI/autônomo.

### 3.2. A proposta de valor está clara?
**Não.** Hoje o usuário que chega à URL principal encontra uma tela de login sem explicação. Mesmo dentro do produto, existem 18 rotas na web cobrindo orçamento por verbas, compartilhamento, assinaturas, metas, carteira de investimentos, perfil MEI, relatórios de IR e agentes MCP. **Um produto que tenta falar ao mesmo tempo com iniciantes endividados, casais, investidores de FIIs e MEIs corre o risco de não parecer excelente para nenhum deles.**

### 3.3. Público-Alvo Recomendado (PO)
- **Público primário (ICP):** Casais e jovens adultos/famílias brasileiras (25–42 anos, renda familiar R$ 6.000–R$ 25.000, classe B/A-) que **já tentaram planilhas ou apps bancários**, sentem falta de planejamento de verbas compartilhadas com privacidade individual e valorizam não entregar credenciais bancárias a terceiros.
- **Público secundário (expansão):** Profissionais autônomos/MEIs (inclusive em tecnologia) que precisam separar finanças PF/PJ e gostam de controle rigoroso (incluindo integração MCP com assistentes de IA).

---

## 4. Análise de Experiência do Usuário (UX) e Pontos de Fricção

| Etapa da Jornada | Estado Atual (Verificado) | Fricção / Risco de Abandono | Recomendação do PO |
|---|---|---|---|
| **Descoberta / Primeira Impressão** | `/` abre `ProtectedPage` (login direto) | Visitante não sabe o que o app faz nem por que criar conta. Taxa de conversão tende a zero fora de indicação direta. | Criar landing page pública clara em `/` (movendo app para `/app` ou renderizando landing para não autenticados) com demonstração visual de verbas compartilhadas. |
| **Cadastro e Acesso Inicial** | E-mail/senha ou OAuth Google/GitHub; sem verificação imediata de e-mail | Risco de contas fake/erros de digitação que impedem recuperação de senha depois; ausência de boas-vindas guiadas. | Enviar verificação de e-mail assíncrona (sem bloquear 1º uso, mas exigida antes de convites/exportações) e criar wizard de 3 passos (Renda → 3 Verbas iniciais → 1º Gasto). |
| **Compreensão do Modelo Mental** | Conceito de "verbas acumuláveis" + "compromisso" + "limite" + "provisão anual" | Alto risco de confusão para quem vem de apps tradicionais ("categorias de gasto"). Premissa #2 ainda não validada! | Substituir jargão contábil por exemplos prontos (templates: "Casal", "Individual", "Autônomo") e tooltips contextuais no 1º mês. |
| **Navegação e Carga Cognitiva** | 18 páginas na web, incluindo Carteira, Negócio (MEI), Agentes IA | Sobrecarga visual para usuários que só querem organizar gastos da casa. | **Ativação progressiva de módulos:** ocultar Carteira, Negócio (MEI) e Agentes IA por padrão, oferecendo ativação em 1 clique nas Configurações ou no onboarding. |
| **Lançamento Diário (Hábito)** | Lançamento 1-toque, voz, widget Android, importação OFX/CSV | Excelente arsenal contra fricção de entrada manual, mas sem validação se vira hábito (Premissa #1 aberta) e sem iOS validado (perde ~20-30% do público classe A/B no Brasil). | Priorizar fluxo PWA instalável excelente no iOS enquanto o app iOS nativo não é validado; medir dias ativos com lançamento. |
| **Acessibilidade** | Uso de `axe-core` nos testes web e atributos `aria-busy`/`role="status"` | Bom sinal técnico, mas testes automatizados cobrem ~30-40% das barreiras reais (teclado, leitor de tela, contraste em todos os temas). | Manter `axe-core` no CI e realizar auditoria manual de teclado nos fluxos críticos (login, lançamento, importação). |

---

## 5. Classificação de Oportunidades (Priorização do PO)

### 5.1. Essenciais (Indispensáveis antes de cobrar ou divulgar amplamente)
1. **Landing Page pública + proposta de valor focada + Página de Planos:** Sem isso, não há aquisição orgânica nem conversão.
2. **Termos de Uso + revisão jurídica/LGPD (e-mail institucional + disclaimers fiscais/financeiros):** Indispensável ao lidar com dados financeiros, IR e DAS MEI.
3. **Onboarding guiado em 3 passos com templates + módulos avançados opcionais (progressive disclosure):** Reduz drasticamente o abandono nos primeiros 5 minutos.
4. **Validação real com 10–15 usuários/casais (encerrar `sintese.md`):** Validar hábito manual/OFX, compreensão de verbas e disposição de pagar antes de construir novos módulos.
5. **Infraestrutura de Billing real (substituir `PremiumAccess` permissivo):** Integrar Stripe ou Mercado Pago/Asaas na web (evitando 15–30% de taxa das lojas no início).
6. **Operação confiável de produção (e-mail transacional profissional, backup off-site automático com teste de restore, monitoramento de erros/uptime, licença do código):** Sem isso, perda de dados financeiros destrói a confiança de forma irreversível.

### 5.2. Importantes (Curto/Médio Prazo — pós-MVP comercial)
1. **Experiência PWA polida para iOS (Safari):** Mitiga a ausência do app iOS nativo para casais onde um parceiro usa Android e o outro usa iPhone (cenário extremamente comum no Brasil!).
2. **Fluxo viral de convite de parceiro(a) para verba compartilhada:** Link de convite via WhatsApp com preview claro do que será compartilhado e do que continua privado.
3. **Conclusão das melhorias de baixa complexidade da Carteira (Issues #156 e #175):** Somente após validar quantos usuários realmente usam o módulo de investimentos.
4. **Analytics de produto respeitando privacidade (ex.: Plausible/PostHog self-hosted sem dados financeiros):** Medir ativação, D7/D30 e conversão para pago.

### 5.3. Opcionais (Médio/Longo Prazo — dependentes de tração)
1. **App iOS nativo (KMP):** Alto custo operacional (macOS/Xcode + conta Apple Developer US$ 99/ano + revisão App Store); só justifica após validar retenção e receita na web/Android/PWA.
2. **Empacotamento distribuível do Desktop (Windows/macOS/Linux):** Público de nicho; a web já cobre 95% do uso em computador.
3. **Automação de entrada via WhatsApp (bot com IA):** Alta demanda no Brasil em 2026, mas mercado já lotado de bots baratos (Controlei, ZapGastos, Jota) e com custo por mensagem/LLM; só faz sentido como diferencial de retenção para assinantes pagos.

### 5.4. Não Recomendadas no Momento
1. **Open Finance nativo (Issue #146 Etapa 2 — Pluggy/Belvo):** Custo variável por usuário conectado, alto volume de chamados de suporte (principal causa de reclamação no Mobills/Organizze) e risco regulatório/LGPD. Adiar até ter receita recorrente que pague a conta e validação explícita via lista de espera.
2. **Novos tipos de ativos complexos (cripto, exterior, opções, renda variável avançada):** Desvia o produto para competir com plataformas especializadas de investimentos (Status Invest, Kinvo, Meu Dinheiro Web), diluindo o foco.
3. **Abertura de código comercial sem definição de licença/estratégia:** Manter o repo público sem `LICENSE` nem modelo *open-core* definido gera risco sem retorno comercial claro.
