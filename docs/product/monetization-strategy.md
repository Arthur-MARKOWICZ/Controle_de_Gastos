# Estratégia de Monetização e Validação Comercial — Controle de Gastos

> **Data:** 24/12/2026  
> **Autores:** Agente 4 (Analista de Mercado) + Agente 3 (Product Owner)  
> **Premissa central:** Não basta copiar o modelo de assinatura dos concorrentes. No Brasil, onde bancos oferecem controle gratuito e Mobills cobra R$ 99,90/ano, o usuário só paga quando o produto resolve uma dor recorrente de alto valor emocional ou financeiro (conflito de dinheiro em casal, medo de estourar o mês/MEI ou dor de cabeça no Imposto de Renda).

---

## 1. Avaliação Detalhada dos Modelos de Monetização (10 Critérios)

### Modelo A — Freemium Individual + Assinatura (Mensal / Anual) com Tier Casal/Família *(RECOMENDADO)*
1. **Funcionamento no produto:** Trial completo de **30 dias sem cartão de crédito** (tempo suficiente para viver 1 ciclo mensal completo + Ritual de Fechamento do Mês). Após 30 dias, quem não assinar migra para o **Plano Gratuito** (uso individual, até 5 verbas ativas, lançamentos ilimitados, recorrências básicas, sem perda de dados). Planos pagos liberam recursos compostos via `identity.application.PremiumAccess`.
2. **Público pagante:** Casais/famílias (classe B/A-, renda familiar R$ 6k–R$ 25k), organizadores disciplinados egressos de planilhas, e autônomos/MEIs.
3. **Valor adicional entregue:** Fim das planilhas quebradas em casal, divisão proporcional justa com privacidade individual, previsão de saldo ("e se?"), detecção de aumento em assinaturas, consolidação de carteira + relatório IR + controle de teto/DAS MEI.
4. **Funcionalidades monetizáveis:**
   - **Pessoal Pro:** Verbas ilimitadas, importação OFX/CSV ilimitada, assinaturas + alertas de reajuste/vencimento, projeção "e se?", carteira de investimentos ampliada, relatórios PDF/XLSX (incl. apoio ao IR), agentes MCP.
   - **Casal / Família (até 2–4 contas):** Tudo do Pessoal Pro + verbas compartilhadas avançadas (divisão proporcional à renda, aprovação de gastos, acerto de contas, papéis assimétricos) em uma única assinatura.
   - **Add-on ou Tier MEI/Autônomo (ou incluso no Pro/Casal):** Separação PF/PJ, teto MEI e alertas de DAS.
5. **Faixa de preço recomendada em R$:**
   - **Pessoal Pro:** R$ 14,90/mês ou **R$ 119,90/ano** (equivale a R$ 9,99/mês — 33% de desconto).
   - **Casal / Família (até 4 pessoas):** R$ 22,90/mês ou **R$ 179,90/ano** (equivale a R$ 14,99/mês para a casa toda, ou R$ 7,50/pessoa para um casal).
6. **Comparação com concorrentes (verificada dez/2026):**
   - Mais barato que **Organizze Manual** (R$ 358,80/ano por pessoa), **Calen** (R$ 199,90/ano), **Minhas Economias** (R$ 199,90/ano) e **Optio Casal** (R$ 599,90/ano).
   - Ligeiramente acima de **Mobills Premium** e **Minhas Finanças Sync** (R$ 99,90/ano), justificado pela profundidade de verbas, compartilhamento assimétrico, MEI e relatórios IR — sem entrar em guerra de preço de R$ 99/ano.
7. **Custos envolvidos:** Gateway de pagamento web (Stripe/Mercado Pago/Asaas: ~3% a 4,99% + taxa fixa, Pix ~1%); se futuramente usar Google Play Billing no Android, taxa de 15% (até US$ 1M/ano); servidor VPS (~R$ 50–R$ 150/mês escalando conforme base); serviço de e-mail transacional (Resend/Postmark/SES: grátis até ~3k e-mails/mês, depois ~US$ 10–20/mês); emissão de NFS-e / contabilidade MEI/ME.
8. **Vantagens e desvantagens:**
   - *Prós:* Receita recorrente previsível; plano anual gera caixa imediato e reduz churn involuntário; plano Casal cria efeito viral orgânico e reduz churn (difícil cancelar algo que o casal usa junto).
   - *Contras:* Exige retenção consistente; conversão freemium→pago em finanças pessoais costuma ser baixa (**[Estimativa]** 2% a 6% dos usuários ativos sem Open Finance).
9. **Complexidade de implementação:** **Média.** O ponto `PremiumAccess` já existe no backend; falta criar módulo `billing` (planos, assinatura, webhooks Stripe/Asaas/Mercado Pago, tela de preços/checkout e gestão de cancelamento).
10. **Potencial de receita e escalabilidade:** **Alto.** Com custo fixo mensal baixo (~R$ 300–R$ 500/mês no início), **~50 assinantes anuais Casal** (~R$ 9.000/ano) já tornam a operação autossustentável em infraestrutura, e **1.000 assinantes** geram **~R$ 140k–R$ 180k/ano** de receita bruta com margem operacional >85%.

---

### Modelo B — Plano B2B / Educadores e Consultores Financeiros (B2B2C) *(OPORTUNIDADE FUTURA — ETAPA 4)*
1. **Funcionamento:** Educadores financeiros, planejadores CFP e mentores pagam uma assinatura mensal para gerenciar 10 a 50 clientes dentro da plataforma, usando o modelo de verbas e fechamento mensal como metodologia.
2. **Público pagante:** Consultores financeiros independentes, mentores de finanças para casais e escritórios de planejamento pessoal.
3. **Valor adicional:** Painel consolidado de clientes (com consentimento explícito), templates de verbas, relatórios padronizados e acompanhamento de progresso sem planilhas por WhatsApp.
4. **Recursos monetizáveis:** Console do consultor, licenças em lote com desconto, marca compartilhada em relatórios PDF.
5. **Faixa de preço estimada:** R$ 99/mês (até 15 clientes) a R$ 249/mês (até 50 clientes).
6. **Comparação:** Concorrentes genéricos (Mobills/Organizze) não atendem bem o fluxo de consultoria; ferramentas de planejamento CFP custam R$ 200–R$ 600+/mês.
7. **Custos envolvidos:** Suporte mais consultivo, desenvolvimento de painel multi-cliente, controles adicionais de permissão/LGPD.
8. **Vantagens e desvantagens:** *Prós:* Ticket médio muito maior e aquisição em lote (1 consultor traz 20 usuários). *Contras:* Ciclo de venda mais longo e requisitos de produto diferentes do B2C.
9. **Complexidade:** **Alta.**
10. **Potencial de receita:** **Médio-Alto** (excelente alavanca após o B2C estar maduro).

---

### Modelo C — Add-on Pago de Open Finance *(CONDICIONADO À ETAPA 4)*
1. **Funcionamento:** Manter os planos base sem Open Finance (preço acessível) e oferecer um complemento opcional **"Conecta Banco"** para quem quiser sincronização automática via Pluggy/Belvo.
2. **Público pagante:** Usuários já retidos que têm 3+ bancos/cartões e preferem pagar extra pela conveniência.
3. **Valor adicional:** Importação automática diária sem baixar arquivos OFX/CSV.
4. **Recursos monetizáveis:** Conexões bancárias automáticas (ex.: 1 a 3 bancos ou ilimitado).
5. **Faixa de preço estimada:** +R$ 15 a R$ 25/mês (ou +R$ 150 a R$ 240/ano), seguindo a estrutura de degrau do Minhas Finanças (+R$ 100/ano para Sync Bank) e Organizze (+R$ 120/ano).
6. **Comparação:** Alinhado com Minhas Finanças Sync Bank (R$ 199,90/ano) e abaixo do Organizze Conectado (R$ 478,80/ano).
7. **Custos envolvidos:** Custo variável por conexão/usuário ativo em agregadores (Pluggy/Belvo), auditoria LGPD/segurança e aumento drástico de chamados de suporte.
8. **Vantagens e desvantagens:** *Prós:* Protege a margem do plano base e atende demanda real de conveniência. *Contras:* Principal fonte de reclamações no mercado BR; inviável para 1 desenvolvedor solo antes de ter caixa.
9. **Complexidade:** **Muito Alta** (técnica, contratual, suporte e compliance).
10. **Potencial de receita:** **Médio** (margem líquida menor devido ao custo do agregador).

---

### Modelo D — Parcerias Comerciais e Afiliados *(COMPLEMENTAR, BAIXA PRIORIDADE)*
1. **Funcionamento:** Indicação transparente de corretoras, contas PJ/MEI, contabilidades digitais ou livros/cursos, sem jamais vender dados (conforme compromisso explícito na Issue #153).
2. **Público pagante:** Parceiros comerciais (CPA/revshare), não o usuário.
3. **Valor adicional:** Curadoria confiável para o usuário (ex.: abrir conta PJ MEI com desconto).
4. **Faixa de receita estimada:** Irrelevante em bases pequenas (<5.000 MAU); só escala com tráfego grande.
5. **Custos / Riscos:** Baixo custo técnico, mas **alto risco de conflito de interesse** e perda de confiança se parecer propaganda invasiva.
6. **Complexidade:** **Baixa.**
7. **Veredito:** Não contar com isso nos primeiros 12 meses.

### Modelo E — Compra Única / Licença Vitalícia *(NÃO RECOMENDADO COMO BASE; VÁLIDO APENAS COMO OFERTA DE FUNDADORES)*
- **Análise:** Como o produto possui custos contínuos (VPS, banco, cotações, manutenção de API/Android/Web), venda única destrói a sustentabilidade a longo prazo. **Exceção tática:** Oferta limitada de **"Apoiador Fundador"** (ex.: 50 vagas por R$ 199 pagamento único ou R$ 99/ano travado para sempre) para validar disposição de pagamento e financiar o primeiro ano de operação.

---

## 2. Visão Crítica do PO: Impacto da Monetização na UX

O Product Owner levanta **três alertas obrigatórios** para proteger a retenção:
1. **Nunca bloquear a saída dos dados:** Exportação dos dados do titular (LGPD) e visualização do histórico já lançado devem permanecer acessíveis mesmo se o usuário cancelar o plano pago. Bloquear dados financeiros gera revolta imediata no Reclame Aqui.
2. **Não colocar paywall antes do "momento aha":** O usuário precisa experimentar pelo menos **um ciclo mensal inteiro** (incluindo criação de verbas, lançamentos e fechamento do mês) antes de ser cobrado. Por isso, o **trial de 30 dias sem cartão** é superior a um paywall rígido no dia 1.
3. **Manter o core de hábito livre:** Conforme o ADR-0043 já sinaliza bem, recorrências básicas e registro de gastos devem continuar gratuitos no plano individual; o paywall deve incidir sobre **alavancas de valor composto** (compartilhamento avançado em casal, importação em lote OFX/CSV ilimitada, relatórios IR, carteira ampliada, perfil MEI e projeção "e se?").

---

## 3. Experimentos Concretos de Validação ANTES de Codificar o Billing

Antes de investir semanas construindo webhooks, gestão de faturas e Google Play Billing, executar **4 experimentos de baixo custo (2 a 4 semanas)**:

1. **Experimento 1 — Página de Preços com "Pré-venda de Fundadores" (Fake Door / Lista VIP):**
   - Publicar a landing page com os 3 planos (Grátis, Pessoal Pro R$ 119,90/ano, Casal R$ 179,90/ano) e botão *"Garantir acesso Fundador com 50% OFF"*.
   - **Métrica de sucesso:** ≥ 8% dos visitantes que chegam à seção de preços clicam em um plano pago e deixam e-mail/respondem 2 perguntas (qual plano escolheram e qual recurso pesou mais).
2. **Experimento 2 — Entrevistas de Disposição de Pagamento (Van Westendorp) com 10–15 casais/usuários piloto:**
   - Recrutar 10–15 usuários reais (especialmente casais) para usar o produto por 14–30 dias (fechando finalmente o ciclo aberto em `docs/ideas/validacao-premissas/sintese.md`).
   - Ao final, aplicar as 4 perguntas de Van Westendorp (preço barato demais / bom negócio / caro mas pagaria / caro demais) e testar **cobrança manual via link de pagamento (Pix/Stripe Payment Link)** para os interessados.
   - **Métrica de sucesso:** ≥ 3 usuários/casais pagam efetivamente um link real (mesmo com desconto de fundador, ex.: R$ 59–R$ 99/ano) sem serem familiares diretos.
3. **Experimento 3 — Teste de Demanda por Open Finance (Fake Door ético):**
   - Na tela `/gastos/importar`, exibir uma aba *"Conexão automática com banco (em avaliação)"* que explica o custo estimado (+R$ 15/mês) e pergunta: *"Você pagaria R$ 15/mês extras por isso?"*.
   - **Métrica de sucesso:** Só justifica avaliar Pluggy/Belvo se >30% dos usuários ativos optarem positivamente sabendo do custo adicional.
4. **Experimento 4 — Validação Sazonal do Relatório IR / MEI (Jan–Abr):**
   - Medir quantos usuários ativos geram o relatório de apoio ao IR ou ativam o perfil MEI; usar isso para decidir se MEI/IR ficam no plano Pro ou formam um pacote específico.
