# Roadmap de Produto e Plano 30/60/90 Dias — Controle de Gastos

> **Data:** 24/12/2026  
> **Autores:** Agente 3 (PO) + Agente 4 (Analista de Mercado)  
> **Nota sobre estimativas:** Conforme boa prática de produto sem capacidade de equipe medida, todas as complexidades são **estimativas relativas** (`Baixa`, `Média`, `Alta`, `Muito Alta`), nunca prazos fictícios.

---

## Etapa 1 — Preparação para Produção (Confiabilidade, Segurança e Base Legal)
*Objetivo: Eliminar todos os bloqueadores técnicos e jurídicos para receber os primeiros usuários externos reais sem risco de perda de dados, falhas silenciosas ou exposição legal.*

### 1.1. Backup automatizado off-site do PostgreSQL + teste de restauração
- **Descrição:** Script/cron diário de `pg_dump` compactado e criptografado enviado para storage externo (R2/B2/S3) com retenção de 30 dias e runbook de restore testado.
- **Problema resolvido:** Risco catastrófico de perda definitiva dos dados financeiros dos usuários em caso de falha da VPS compartilhada.
- **Justificativa:** Bloqueador absoluto para produção em qualquer software financeiro.
- **Valor para o usuário:** Garantia real de que anos de histórico financeiro não desaparecem.
- **Impacto comercial esperado:** Proteção da reputação e viabilidade da operação.
- **Prioridade:** Crítica (P0).
- **Complexidade estimada:** Baixa–Média.
- **Dependências:** Conta em provedor S3-compatível (ex.: Cloudflare R2 ou Backblaze B2).
- **Critérios de aceitação:** Backup diário rodando automaticamente; alerta em caso de falha; restore completo testado em banco limpo com integridade verificada (Flyway + contagem de registros).
- **Forma de validação:** Simulação prática de restore em container PostgreSQL zerado registrada em log operacional.

### 1.2. Monitoramento de uptime, erros e recursos da VPS
- **Descrição:** Monitor externo de disponibilidade HTTPS (`/actuator/health`), alertas de erro 5xx, uso de disco/RAM/CPU na VPS e captura de exceções sem PII (ex.: Sentry).
- **Problema resolvido:** Quedas silenciosas e falta de visibilidade de erros reais no cliente web/Android/API.
- **Justificativa:** Premissa #4 (`sintese.md`) sobre folga da VPS está aberta; não há observabilidade ativa hoje.
- **Valor para o usuário:** Aplicativo estável e correção rápida de bugs.
- **Impacto comercial esperado:** Redução de churn causado por indisponibilidade no momento de registrar gastos.
- **Prioridade:** Crítica (P0).
- **Complexidade estimada:** Baixa–Média.
- **Dependências:** Domínio HTTPS de produção ativo.
- **Critérios de aceitação:** Alerta disparado em <2 min em simulação de queda; alerta de disco >80% e RAM >85%; teste de carga leve (k6 com 50 usuários simultâneos) executado e documentado.
- **Forma de validação:** Simulação controlada de falha e relatório de teste de carga arquivado.

### 1.3. E-mail transacional profissional e canal institucional LGPD/Suporte
- **Descrição:** Substituir Gmail SMTP por provedor transacional com domínio próprio (SPF/DKIM/DMARC — ex.: Resend/SES/Postmark), ativar verificação assíncrona de e-mail e trocar `TITULAR_CONTACT_EMAIL` de Gmail pessoal para `privacidade@<dominio>`.
- **Problema resolvido:** Limite/bloqueio de envio do Gmail pessoal, e-mails de recuperação caindo em spam e exposição de e-mail pessoal do desenvolvedor.
- **Justificativa:** Credibilidade comercial e confiabilidade da recuperação de senha/convites.
- **Valor para o usuário:** Recuperação de conta e convites de casal chegando na caixa de entrada.
- **Impacto comercial esperado:** Menor taxa de abandono no cadastro/recuperação e imagem profissional.
- **Prioridade:** Crítica (P0).
- **Complexidade estimada:** Baixa.
- **Dependências:** Domínio próprio configurado com DNS.
- **Critérios de aceitação:** E-mails entregues com SPF/DKIM/DMARC aprovados (score ≥9/10 em mail-tester); contato institucional publicado em `/privacidade` e configurações.
- **Forma de validação:** Envio real de recuperação de senha e verificação para contas Gmail, Outlook e iCloud.

### 1.4. Termos de Uso, aceite versionado e definição de licença/visibilidade do repositório
- **Descrição:** Publicar rota `/termos` com isenções financeiras/fiscais claras (IR, DAS MEI, cotações, projeções), registrar versão+timestamp do aceite no cadastro, atualizar `/privacidade` e definir licença/visibilidade do repositório GitHub.
- **Problema resolvido:** Exposição jurídica ao oferecer relatórios de IR e cálculos fiscais sem contrato de uso, e ambiguidade de propriedade intelectual em repo público sem `LICENSE`.
- **Justificativa:** Bloqueador legal/comercial para abertura pública.
- **Valor para o usuário:** Clareza sobre direitos, limites da ferramenta e privacidade.
- **Impacto comercial esperado:** Proteção jurídica do negócio e maior confiança de usuários exigentes.
- **Prioridade:** Crítica (P0).
- **Complexidade estimada:** Baixa.
- **Dependências:** Revisão jurídica básica recomendada antes de cobrança em escala.
- **Critérios de aceitação:** `/termos` publicado e linkado no cadastro/rodapé; banco registra aceite versionado; repositório com política clara (privado ou licença explícita).
- **Forma de validação:** Teste de fluxo de cadastro exigindo aceite e conferência no banco.

---

## Etapa 2 — MVP Comercial (Validação de Proposta de Valor e Primeiros Pagantes)
*Objetivo: Tornar o produto compreensível em 60 segundos, eliminar fricção inicial, validar as premissas abertas com 15–30 usuários/casais reais e faturar os primeiros assinantes.*

### 2.1. Landing Page pública + Página de Planos com foco em Verbas e Casais
- **Descrição:** Separar a vitrine pública (`/`) do app autenticado (`/app` ou renderização condicional), comunicando claramente a proposta de valor ("Orçamento por verbas acumuláveis — sozinho ou em casal — com privacidade real"), capturas reais, comparativo transparente e tabela de planos (Grátis, Pessoal Pro R$ 119,90/ano, Casal R$ 179,90/ano).
- **Problema resolvido:** Visitantes hoje batem numa tela de login vazia sem entender o produto.
- **Justificativa:** Pré-requisito de qualquer estratégia de aquisição e teste de preços.
- **Valor para o usuário:** Entender em 30 segundos se o produto resolve sua dor antes de criar conta.
- **Impacto comercial esperado:** Habilitar conversão visitante → cadastro (meta inicial: ≥10% em tráfego qualificado).
- **Prioridade:** Crítica (P0).
- **Complexidade estimada:** Média.
- **Dependências:** Decisão final de posicionamento e marca/domínio.
- **Critérios de aceitação:** Página responsiva (mobile-first), Lighthouse Performance/SEO/A11y ≥90, CTA claro para trial de 30 dias sem cartão e seção de preços com medição de cliques.
- **Forma de validação:** Teste com 5 pessoas fora do círculo técnico ("teste dos 5 segundos") + taxa de conversão na primeira divulgação.

### 2.2. Onboarding guiado em 3 passos + Ativação Progressiva de Módulos
- **Descrição:** Wizard inicial rápido (1. Perfil: Individual / Casal / MEI → 2. Renda mensal aproximada → 3. Template de 4–5 verbas iniciais editáveis + 1º gasto) e **ocultação padrão** de Carteira, Negócio (MEI) e Agentes IA no menu lateral até o usuário ativar o módulo nas Configurações (ou escolher o perfil correspondente no onboarding).
- **Problema resolvido:** Sobrecarga cognitiva das 18 rotas atuais e incompreensão do conceito de "verbas acumuláveis".
- **Justificativa:** Reduz abandono no dia 1 e resolve o conflito entre riqueza técnica e simplicidade de UX.
- **Valor para o usuário:** Sair com orçamento funcional em menos de 3 minutos sem se assustar com termos de FIIs ou DAS MEI.
- **Impacto comercial esperado:** Aumento direto na taxa de ativação (usuários que criam verbas e registram ≥3 gastos na 1ª semana).
- **Prioridade:** Alta (P1).
- **Complexidade estimada:** Média.
- **Dependências:** Definição dos templates de verbas (Casal, Individual, Autônomo).
- **Critérios de aceitação:** Novo usuário conclui setup em ≤3 passos (com opção de pular); módulos avançados ficam ocultos por padrão para perfil Individual/Casal e podem ser ligados/desligados em 1 clique.
- **Forma de validação:** Observação gravada/assistida com 5 novos usuários + medição de conclusão do onboarding (meta ≥70%).

### 2.3. Piloto Estruturado de Validação (15–30 usuários/casais) + Fechamento de `sintese.md`
- **Descrição:** Executar ciclo real de 30 dias com 10–15 casais/usuários reais, medindo hábito de lançamento (manual/voz/OFX), compreensão de verbas, uso do compartilhamento assimétrico e disposição a pagar (Van Westendorp + oferta manual de Fundadores via link Pix/Stripe).
- **Problema resolvido:** Zero evidência empírica hoje (todas as premissas em `sintese.md` estão abertas).
- **Justificativa:** Evita construir billing complexo ou novas features em cima de premissas não comprovadas.
- **Valor para o usuário:** Produto refinado com base em problemas reais de uso diário.
- **Impacto comercial esperado:** Primeiros 3–10 clientes pagantes reais validando o preço.
- **Prioridade:** Crítica (P0).
- **Complexidade estimada:** Baixa (operacional/pesquisa, sem código pesado).
- **Dependências:** Itens 1.1–1.4, 2.1 e 2.2.
- **Critérios de aceitação:** `docs/ideas/validacao-premissas/sintese.md` preenchido com evidências reais de ≥10 usuários; ≥3 pagamentos reais (não familiares diretos) confirmados.
- **Forma de validação:** Relatório de entrevistas, métricas de retenção D14/D30 do piloto e comprovantes de pagamento.

### 2.4. Módulo de Billing Web (Stripe / Mercado Pago / Asaas) + Ativação real do `PremiumAccess`
- **Descrição:** Implementar módulo `billing` no backend (planos Grátis, Pessoal Pro, Casal/Família, trial de 30 dias sem cartão, checkout web com cartão/Pix, webhooks idempotentes, portal de cancelamento) e trocar a implementação permissiva de `PremiumAccess` pela verificação real de assinatura ativa.
- **Problema resolvido:** Impossibilidade de cobrar de forma escalável e recorrente.
- **Justificativa:** O ponto de extensão `PremiumAccess` e os testes `PremiumDeniedApiIntegrationTest` já estão prontos no backend; falta apenas conectar o gateway após validar o preço no item 2.3.
- **Valor para o usuário:** Contratação transparente, trial sem surpresas e cancelamento em 1 clique sem burocracia.
- **Impacto comercial esperado:** Habilitação de MRR/ARR recorrente com margem >90% (checkout web sem taxa de 15–30% das lojas no início).
- **Prioridade:** Alta (P1 — imediatamente após validação 2.3).
- **Complexidade estimada:** Média–Alta.
- **Dependências:** Validação de preço (2.3) e definição de CNPJ/emissão fiscal.
- **Critérios de aceitação:** Trial de 30 dias automático; upgrade/downgrade/cancelamento funcionando via webhook; dados do usuário permanecem legíveis/exportáveis após expiração; cobertura de testes seguindo ADR-0030.
- **Forma de validação:** Testes em sandbox + compra real em produção com cartão/Pix de teste e cancelamento completo.

---

## Etapa 3 — Crescimento (Aquisição Orgânica, Retenção e Conversão)
*Objetivo: Escalar de 10–30 usuários piloto para 300–1.000+ usuários ativos e 50–150 assinantes anuais pagantes, fortalecendo o efeito viral de casais e a retenção multi-mês.*

### 3.1. Fluxo Viral de Convite de Casal/Família (via WhatsApp) + Experiência PWA para iOS
- **Descrição:** Otimizar o convite de verba compartilhada com link amigável para WhatsApp (mostrando claramente o que será compartilhado e garantindo que o restante das contas continua privado) e polir a experiência PWA no Safari iOS (ícone, viewport, atalho de lançamento rápido).
- **Problema resolvido:** Atrito quando um cônjuge usa Android e o outro usa iPhone (cenário muito comum no público classe B/A- no Brasil).
- **Justificativa:** Resolve a maior lacuna de plataforma sem o alto custo imediato de manter build nativo iOS/Xcode.
- **Valor para o usuário:** Casal inteiro consegue usar junto independente do celular.
- **Impacto comercial esperado:** Fator viral orgânico (cada usuário Casal traz +1 usuário qualificado a CAC zero) e maior retenção.
- **Prioridade:** Alta (P1).
- **Complexidade estimada:** Média.
- **Dependências:** Etapa 2 concluída.
- **Critérios de aceitação:** Convite aceito em <2 minutos no Safari iOS; PWA instalável na tela inicial do iPhone com fluxo de lançamento rápido sem quebras de layout.
- **Forma de validação:** Testes práticos em iPhone físico + taxa de aceitação de convites (meta ≥60%).

### 3.2. Analytics de Produto Privado (Funil de Ativação, Retenção e Conversão)
- **Descrição:** Instrumentar eventos estritamente anônimos de funil (sem valores monetários nem descrições) — ex.: `onboarding_completed`, `first_expense_logged`, `ofx_imported`, `shared_invite_accepted`, `month_closing_completed`, `trial_converted` — em ferramenta leve respeitando LGPD (ex.: PostHog/Plausible).
- **Problema resolvido:** Operar "no escuro" sem saber onde os usuários desistem ou quais recursos predizem conversão paga.
- **Justificativa:** Decisões de crescimento precisam de dados reais de coorte (D7, D30, M3).
- **Valor para o usuário:** Melhorias focadas nos pontos reais de abandono.
- **Impacto comercial esperado:** Otimização contínua da conversão trial → pago.
- **Prioridade:** Média–Alta (P2).
- **Complexidade estimada:** Baixa–Média.
- **Dependências:** Política de privacidade atualizada.
- **Critérios de aceitação:** Zero PII ou dado financeiro nos eventos; dashboard semanal de ativação, D30 e conversão funcional.
- **Forma de validação:** Auditoria dos payloads enviados + leitura da primeira coorte mensal.

### 3.3. Motor de Conteúdo e Aquisição Orgânica (Casais, Verbas e Temporada IR/MEI)
- **Descrição:** Criar calculadoras gratuitas e páginas SEO de alta intenção na web (ex.: *"Calculadora de divisão proporcional de gastos para casais"*, *"Planilha vs. Verbas Acumuláveis"*, *"Checklist teto MEI e IR"*), com CTA direto para o trial de 30 dias.
- **Problema resolvido:** Dependência de divulgação manual pontual e inviabilidade de pagar CAC caro em Google Ads contra Mobills/bancos.
- **Justificativa:** Ferramentas gratuitas de divisão proporcional para casais capturam exatamente o ICP no momento da dor.
- **Valor para o usuário:** Utilidade imediata antes mesmo de criar conta.
- **Impacto comercial esperado:** Fluxo contínuo de cadastros orgânicos com CAC próximo de zero.
- **Prioridade:** Média–Alta (P2).
- **Complexidade estimada:** Baixa–Média.
- **Dependências:** Landing page (2.1).
- **Critérios de aceitação:** 2 calculadoras públicas interativas no ar + 3 guias práticos indexados no Google.
- **Forma de validação:** Tráfego orgânico mensal e cadastros atribuídos por UTM/referrer.

### 3.4. Melhorias de Retenção Pós-Piloto (Carteira #156/#175 e Ajustes de OFX/CSV)
- **Descrição:** Implementar parsers adicionais para bancos/cartões brasileiros mais reportados no piloto (Nubank, Itaú, Inter, Bradesco, BTG, XP) na importação OFX/CSV e, se validado uso relevante da Carteira, concluir issues #156 (divisão Ações/FIIs/Fiagros) e #175 (indicadores no backend).
- **Problema resolvido:** Fricção na importação de extratos/faturas reais de bancos brasileiros e lacunas da carteira.
- **Justificativa:** Importação OFX/CSV sem dor é o pilar que substitui Open Finance nas Etapas 2–3.
- **Valor para o usuário:** Importar a fatura do mês em 30 segundos sem erros de formato.
- **Impacto comercial esperado:** Redução de churn no 2º e 3º mês.
- **Prioridade:** Média (P2).
- **Complexidade estimada:** Média.
- **Dependências:** Feedback real de arquivos anonimizados dos usuários do piloto.
- **Critérios de aceitação:** Suporte testado aos 6 maiores emissores BR (fatura e extrato) com zero duplicidade na reimportação.
- **Forma de validação:** Suíte de testes com fixtures reais anonimizadas + taxa de sucesso de importação >95%.

---

## Etapa 4 — Evolução e Diferenciação (Expansão Condicionada a Tração)
*Objetivo: Expandir canais, receita e barreiras competitivas somente após validar retenção e faturamento recorrente nas Etapas 2 e 3.*

### 4.1. Avaliação e eventual Add-on Pago de Open Finance (Issue #146 Etapa 2)
- **Descrição:** Se o experimento de *fake door* (≥30% de interesse pagante) e o caixa recorrente justificarem, contratar agregador (Pluggy/Belvo) via novo ADR como add-on pago (+R$ 15–R$ 25/mês).
- **Problema resolvido:** Conveniência máxima para usuários multi-banco dispostos a pagar pela automação.
- **Justificativa:** Evita subsidiar custo variável alto no plano base.
- **Valor para o usuário:** Sincronização automática opcional mantendo a privacidade como escolha.
- **Impacto comercial esperado:** Aumento de ARPU (receita média por usuário pagante).
- **Prioridade:** Baixa no curto prazo / Alta se validado (P3).
- **Complexidade estimada:** Muito Alta.
- **Dependências:** Caixa positivo + validação de demanda + novo ADR de segurança/LGPD.
- **Critérios de aceitação:** ADR aprovado, consentimento granular, monitoramento de falhas por banco e margem positiva por assinante do add-on.
- **Forma de validação:** Piloto pago com 20 assinantes antes de abertura geral.

### 4.2. App iOS Nativo (KMP) e Google Play Billing (se necessário)
- **Descrição:** Validar e publicar o cliente iOS nativo (via macOS/CI GitHub Actions macOS runner + conta Apple Developer) e avaliar faturamento in-app se exigido pelas lojas.
- **Problema resolvido:** Experiência nativa completa (incluindo widgets iOS e ditado nativo) para usuários Apple.
- **Justificativa:** Só compensa o custo fixo/manutenção quando a base iOS via PWA comprovar demanda e receita.
- **Valor para o usuário:** Experiência de primeira classe no iPhone.
- **Impacto comercial esperado:** Aumento de conversão e retenção no público classe A/B.
- **Prioridade:** P3 (condicionada a tração).
- **Complexidade estimada:** Alta.
- **Dependências:** ≥100 assinantes pagos ou >35% dos ativos usando PWA no iOS.
- **Critérios de aceitação:** Build iOS publicado na App Store com paridade das telas principais e testes automatizados no CI.
- **Forma de validação:** Nota ≥4,5 na App Store e retenção D30 igual ou superior ao Android.

### 4.3. Plano B2B2C para Educadores e Consultores Financeiros
- **Descrição:** Painel para planejadores financeiros acompanharem carteiras/verbas de clientes (com consentimento) em planos em lote (R$ 99–R$ 249/mês).
- **Problema resolvido:** Consultores hoje sofrem com planilhas desatualizadas enviadas por WhatsApp.
- **Justificativa:** Canal de aquisição em lote com ticket alto.
- **Valor para o usuário:** Acompanhamento profissional integrado ao orçamento diário.
- **Impacto comercial esperado:** Nova vertical de receita recorrente com menor churn.
- **Prioridade:** P3.
- **Complexidade estimada:** Alta.
- **Dependências:** Produto B2C estabilizado e 5+ entrevistas com educadores financeiros.
- **Critérios de aceitação:** Console multi-cliente com revogação instantânea de acesso pelo titular e cobrança por faixa de clientes.
- **Forma de validação:** 3 consultores pagantes trazendo ≥30 clientes finais.

---

## Plano de Ação — 30, 60 e 90 Dias

### Primeiros 30 Dias — "Blindar Produção e Destravar a Primeira Impressão"
- **Congelar novas funcionalidades de domínio** (não adicionar novos tipos de ativos, bots ou integrações).
- Implementar **backup diário off-site do PostgreSQL + teste de restore** (1.1).
- Configurar **uptime + alertas de disco/RAM/5xx + teste de carga leve na VPS** (1.2).
- Migrar e-mail transacional para **provedor profissional com domínio próprio** e atualizar **e-mail institucional LGPD** (1.3).
- Publicar **Termos de Uso (`/termos`) + aceite versionado** e definir **licença/visibilidade do repositório** (1.4).
- **Marco de saída (Dia 30):** Sistema seguro, monitorado, com backup testado e juridicamente pronto para usuários externos.

### 31 a 60 Dias — "Vitrine, Onboarding e Piloto Real com 15–30 Usuários/Casais"
- Publicar **Landing Page pública + Página de Planos** focada em Verbas Acumuláveis e Casais (2.1).
- Entregar **Onboarding em 3 passos + ativação progressiva de módulos** (ocultando Carteira/MEI/MCP por padrão) (2.2).
- Recrutar **15–30 usuários reais (meta: pelo menos 8–10 casais)** para piloto de 30 dias em comunidades (TabNews, Reddit BR, rede estendida sem enviesar com família próxima) e preencher `sintese.md` (2.3).
- Rodar experimento de **disposição a pagar (Van Westendorp + link manual de Fundadores)** e *fake door* ético de Open Finance.
- **Marco de saída (Dia 60):** Premissas validadas ou corrigidas com dados reais + primeiros 3–10 pagantes manuais confirmando preço e posicionamento.

### 61 a 90 Dias — "Billing Automatizado, PWA iOS e Motor Orgânico"
- Implementar **módulo de Billing Web (Stripe/Mercado Pago/Asaas)** substituindo `PremiumAccess` permissivo, com trial de 30 dias sem cartão (2.4).
- Otimizar **convite de casal via WhatsApp + PWA iOS** (3.1) e corrigir parsers OFX/CSV dos principais bancos BR reportados no piloto (3.4).
- Instrumentar **analytics anônimo de funil/retenção** (3.2) e publicar **1ª calculadora gratuita SEO** (*Divisão proporcional de gastos para casais*) (3.3).
- Abrir **Beta Aberto / Lançamento Público Pago** com oferta de Fundadores.
- **Marco de saída (Dia 90):** Produto em produção comercial cobrando automaticamente, funil mensurado e primeiros 20–50 assinantes pagos.
