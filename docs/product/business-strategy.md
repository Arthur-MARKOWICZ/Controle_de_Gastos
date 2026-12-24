# Estratégia de Negócio e Go-To-Market — Controle de Gastos

> **Data:** 24/12/2026  
> **Autores:** Agente 3 (PO) + Agente 4 (Analista de Mercado)

---

## 1. Posicionamento Estratégico

**Frase de posicionamento:**
> *"Para casais e pessoas organizadas no Brasil que cansaram de planilhas quebradas e de apps bancários que só mostram o passado, o **Controle de Gastos** é o sistema de orçamento por verbas acumuláveis que permite planejar o mês, dividir contas proporcionalmente com privacidade individual e fechar o mês sem surpresas — sem precisar entregar a senha do seu banco."*

**O que o produto É vs. O que NÃO tenta ser:**
- **É:** Planejamento intencional por verbas (estilo YNAB adaptado à realidade brasileira), com gestão compartilhada assimétrica para casais/famílias, privacidade por design e módulos avançados opcionais (Carteira, MEI, IR, MCP).
- **NÃO é:** Mais um "anotador de gastos grátis com anúncios", nem um bot descartável de WhatsApp, nem uma plataforma de trade de investimentos.

---

## 2. Proposta de Valor por Segmento

| Segmento | Dor Principal | Como o Controle de Gastos Resolve | Gatilho de Pagamento |
|---|---|---|---|
| **Primário: Casais e Famílias (25–42 anos, renda R$ 6k–R$ 25k)** | Brigas/atrito na divisão de despesas; ou compartilham tudo sem privacidade, ou usam planilhas/Splitwise sem visão de orçamento. | Verbas compartilhadas assimétricas, divisão proporcional à renda, aprovação de gastos, acerto de contas e ritual de fechamento mensal em **1 única assinatura**. | Evitar conflito financeiro e economizar horas/mês por **R$ 14,99/mês (R$ 179,90/ano para o casal)**. |
| **Secundário: Organizadores Individuais (egressos de planilhas)** | Apps bancários só olham o passado; despesas anuais (IPVA/IPTU) estouram o mês; medo de sincronização quebrada. | Verbas acumuláveis, provisão anual, simulação "e se?", importação OFX/CSV sem duplicados e privacidade radical. | Controle real do saldo futuro por **R$ 9,99/mês no anual (R$ 119,90/ano)**. |
| **Expansão: Autônomos / MEIs e Público Tech** | Mistura PF/PJ, risco de estourar teto MEI, dor de cabeça no IR, vontade de consultar finanças com IA. | Perfil PF/PJ + teto MEI + DAS + Relatório de apoio ao IR (PDF/XLSX) + servidor MCP seguro com pareamento. | Economia de tempo no IR e tranquilidade fiscal inclusos no plano pago. |

---

## 3. Modelo de Negócio e Economia Unitária (Estimativas)

- **Modelo:** SaaS B2C com **Trial completo de 30 dias sem cartão** → **Freemium individual funcional** + **Assinaturas Anuais/Mensais** (Pessoal Pro: R$ 119,90/ano | Casal/Família: R$ 179,90/ano).
- **Canal de cobrança inicial:** Web (Stripe / Mercado Pago / Asaas com Pix e Cartão parcelado — fundamental no Brasil, onde 12x sem juros ou Pix anual aumenta conversão). Evita a taxa de 15–30% de Google Play/App Store na fase inicial.
- **[Estimativa] Estrutura de custos inicial (até 500 usuários ativos):**
  - Infraestrutura VPS + Storage de Backup Off-site + Domínio: ~R$ 100–R$ 200/mês.
  - E-mail transacional + Monitoramento/Erros: R$ 0–R$ 100/mês (free tiers iniciais).
  - Gateway de pagamento: variável (~1% Pix a ~4,5% cartão).
  - **Ponto de equilíbrio operacional (infra):** ~30 a 50 assinantes anuais (~R$ 4.500–R$ 8.000/ano). *Nota: Não inclui remuneração do tempo do desenvolvedor; para sustentabilidade plena como negócio solo (ex.: R$ 10k/mês brutos), a meta de médio prazo é ~800–1.000 assinantes anuais.*

---

## 4. Estratégia para Conquistar os Primeiros Usuários (0 → 100 → 1.000)

**Princípio:** Não gastar em mídia paga (Google/Meta Ads) antes de provar retenção D30 e conversão trial → pago.

1. **Onda 1 — Primeiros 15–30 usuários/casais (Piloto de Validação, Dias 31–60):**
   - **Comunidades de alta afinidade (sem spam, com transparência de *build in public*):**
     - **TabNews:** Artigo técnico-produto contando a arquitetura de privacidade, verbas acumuláveis e servidor MCP com pareamento seguro (atrai *early adopters* exigentes e público tech/MEI).
     - **Reddit Brasil (`r/financaspessoais`, `r/investimentos`, `r/conselhosdecarreira`):** Post genuíno pedindo 10 casais/usuários de planilhas para testar gratuitamente por 30 dias em troca de feedback honesto.
     - **Rede estendida de 2º grau:** Pedir a amigos que indiquem 1 casal conhecido (evitar amigos íntimos/família que elogiam por educação).
2. **Onda 2 — De 30 a 300 usuários (Lançamento Fundadores, Dias 61–120):**
   - **Oferta "Apoiador Fundador":** Primeiras 50 vagas com desconto vitalício (ex.: R$ 89,90/ano Pessoal ou R$ 129,90/ano Casal travado enquanto mantiver assinatura ativa). Gera urgência honesta e caixa inicial.
   - **Loop viral de casal:** Todo usuário que cria uma verba compartilhada convida o parceiro via WhatsApp com mensagem clara (*"Criei nossa verba de Casa no Controle de Gastos — seus gastos pessoais continuam privados"*).
   - **Mini-ferramentas gratuitas (Engineering as Marketing):** Publicar *"Calculadora gratuita de divisão proporcional de gastos para casais"* em página pública indexável no Google, com botão *"Leve esse plano para o seu mês no Controle de Gastos"*.
3. **Onda 3 — De 300 a 1.000+ usuários (Crescimento Sustentável, Meses 4–12):**
   - **Conteúdo orgânico em vídeo curto (Reels/TikTok/YouTube Shorts):** Roteiros práticos de 45s sobre *"Como dividir contas no casal sem brigar (método proporcional)"*, *"Como não ser surpreendido pelo IPVA em janeiro (verbas acumuláveis)"* e *"Por que não conecto minha senha do banco em app de finanças"*.
   - **Campanha sazonal de IRPF (Fev–Abr) e Planejamento de Ano Novo (Dez–Jan):** Os dois maiores picos naturais de busca por organização financeira no Brasil.
   - **Parcerias micro-influenciadores de finanças para casais e educação financeira** (comissão recorrente de 20–30% por indicação paga, sem custo fixo antecipado).

---

## 5. Estratégia de Retenção (O Verdadeiro Motor de Receita)

Em finanças pessoais, o maior inimigo não é o concorrente — é o **abandono na 2ª semana**. O produto já tem armas excelentes no código que precisam ser orquestradas na jornada:
1. **Semana 1 (Ativação):** Onboarding em 3 passos + 1ª importação OFX/CSV ou 3 lançamentos manuais/por voz.
2. **Semana 2–3 (Hábito leve):** Widget de saldo no Android + lançamento em 1 toque + alertas úteis (vencimento de conta e reajuste de assinatura — sem spam).
3. **Dia 28–31 (Momento Aha / Ancoragem):** **Ritual de Fechamento do Mês** (ADR-0036) — momento emocional de alívio e clareza em que o usuário vê quanto sobrou em cada verba, acerta contas com o parceiro e vira o mês com calma. **É exatamente após o 1º fechamento mensal que o trial de 30 dias deve apresentar o convite de assinatura.**

---

## 6. Diferenciação Competitiva Defensável

1. **Verbas compartilhadas assimétricas + divisão proporcional à renda + acerto de contas** em um preço 3x menor que o Optio Casal e 2x menor que 2 contas do Organizze.
2. **Privacidade verificável por design:** Sem exigir acesso bancário (OFX/CSV local), sem vender dados, MFA TOTP, Argon2id, exportação/exclusão real LGPD.
3. **Profundidade brasileira genuína:** Provisão anual (IPVA/IPTU), CDI diário oficial do BCB, perfil MEI/DAS e relatório de apoio ao IR — coisas que YNAB e Monarch jamais farão para o Brasil.
4. **Agentes de IA (MCP) com segurança real (pareamento + confirmação de escrita):** Diferencial técnico atraente para o nicho *tech* que gera boca a boca qualificado.
