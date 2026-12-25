# Auditoria de Preparação para Produção — Controle de Gastos

> **Data da auditoria:** 24/12/2026  
> **Repositório:** `Arthur-MARKOWICZ/Controle_de_Gastos` (commit `7241e6c`)  
> **Autores:** Agente 3 (PO) + Agente 4 (Analista de Mercado)  
> **Legenda de classificação:** `Pronto` | `Precisa de melhorias` | `Bloqueador para produção` | `Não foi possível verificar`

---

## 1. Dimensão Técnica (16 Itens)

| # | Item | Classificação | Justificativa (Evidência do Código) | Ações Necessárias |
|---|---|---|---|---|
| 1 | **Arquitetura** | **Pronto** | Monólito modular bem estruturado (Spring Modulith 2.1.1, 12 módulos, 51 ADRs, OpenAPI gerado do código, contratos claros entre módulos). | Congelar expansão de novos módulos até validar o produto atual; manter verificação modular no CI. |
| 2 | **Qualidade e organização do código** | **Pronto** | Organização exemplar, convenções consistentes, hooks de pre-commit (`lefthook.yml`), specs em `openspec/`, lint e tipagem estrita. | Reduzir complexidade do arquivo `web/src/lib/api.ts` (47 KB) dividindo por domínio gradualmente. |
| 3 | **Segurança** | **Precisa de melhorias** | Excelente base (Argon2id, JWT 15m, refresh rotativo com revogação no banco, cookie `HttpOnly/Secure/SameSite=Strict`, TOTP AES-256-GCM, rate limit HMAC, `springdoc` desligado em prod). **Porém:** cadastro não verifica e-mail imediatamente; repositório é público sem `LICENSE`; não há evidência de varredura automatizada de dependências (Dependabot/Trivy) no CI. | Ativar verificação de e-mail assíncrona (obrigatória para ações sensíveis/convites); adicionar Dependabot/OWASP check no CI; definir política de privacidade/licença do repo (tornar privado ou definir licença explícita). |
| 4 | **Proteção de dados financeiros** | **Pronto** | Minimização de dados em eventos/alertas (ADR-0043: sem valores/descrições em notificações), exclusão lógica + atendimento do titular (exportação e exclusão de conta), HTTPS obrigatório em produção. | Revisar política de retenção de arquivos OFX/CSV temporários e confirmar em teste prático que não ficam em disco/logs. |
| 5 | **Autenticação e autorização** | **Precisa de melhorias** | Fluxos de login, MFA, OAuth Google/GitHub, pareamento MCP e autorização por recurso no backend estão implementados e testados. **Porém:** `PremiumAccess` libera todas as contas (sem controle real de plano); não há perfil/console administrativo separado verificado para suporte operacional. | Implementar controle real de planos no `PremiumAccess` antes de cobrar; confirmar separação de privilégios administrativos em teste prático. |
| 6 | **Tratamento de erros** | **Precisa de melhorias** | Handlers de exceção por módulo (ex.: `AlertExceptionHandler`, `PremiumRequiredException`) e testes de erros (ADR-0030). **Porém:** não há agregador central de erros em produção (ex.: Sentry) para detectar falhas reais no frontend/mobile/backend. | Integrar captura de erros (ex.: Sentry self-hosted ou plano gratuito com sanitização de PII/dados financeiros). |
| 7 | **Testes automatizados** | **Precisa de melhorias** | 412 arquivos de teste (`backend: 194`, `web: 105`, `mobile: 75`, `desktop: 27`, `mcp: 11`), Testcontainers, JaCoCo/Kover/Vitest e `axe-core`. Há jornadas E2E em Playwright (`web/e2e/`, `make e2e`, job `e2e` no PR) para cadastro/login, verba e gasto, compartilhamento e exclusão de conta. **Porém:** a importação OFX não tem jornada E2E; iOS não é testado; execução real da suíte não foi rodada nesta auditoria estática. | Adicionar a jornada de importação OFX e validar build real em ambiente de staging. |
| 8 | **Integridade do banco de dados** | **Pronto** | PostgreSQL 18, 43 migrações Flyway versionadas, `ddl-auto: validate`, `open-in-view: false`, FKs restritivas para autoria (ADR-0023, V13), índices `pg_trgm` e fingerprint de importação (V35). | Validar política de rollback de migrações destrutivas e testar restore completo em banco limpo. |
| 9 | **Performance** | **Não foi possível verificar** | Boas práticas no código (índices, cotações 1x/dia, `open-in-view: false`), mas **não existem benchmarks nem testes de carga registrados**; a própria `sintese.md` marca a folga da VPS como `ainda aberta`. | Executar teste de carga leve (k6) simulando 50–100 usuários simultâneos na VPS antes de divulgação pública. |
| 10 | **Escalabilidade** | **Precisa de melhorias** | Arquitetura modular permite evoluir bem, mas a infraestrutura atual roda tudo (Nginx + PostgreSQL + Backend Java 25 + Next.js) em **uma única VPS compartilhada** na Hostinger (`103.199.187.185`). | Documentar limites de RAM/CPU da VPS (especialmente JVM + PostgreSQL + Next.js) e plano de migração para banco gerenciado ou VPS dedicada ao atingir 500+ usuários ativos. |
| 11 | **Infraestrutura (E-mail e VPS)** | **Bloqueador para produção** | Envio de e-mail transacional (recuperação de senha) depende de **Gmail SMTP pessoal** (`GMAIL_SMTP_USERNAME` / `APP_PASSWORD`), sujeito a limite diário baixo (~500/dia), bloqueio de conta e queda em spam. | Migrar para provedor transacional profissional com domínio próprio e SPF/DKIM/DMARC (ex.: Amazon SES, Resend ou Postmark). |
| 12 | **Deploy** | **Precisa de melhorias** | Pipeline automatizado via GitHub Actions publicando no GHCR + `deploy-hook.sh` por pull (ADR-0041) com validação de `runtime.env`. **Porém:** Nginx/HTTPS é manual fora do ciclo (`install-https.sh`) e há breve indisponibilidade no `compose up` (sem zero-downtime/staging separado verificado). | Documentar e testar procedimento de rollback (`rollback.sh`) na prática; criar ambiente de homologação (staging) ou validação pré-deploy. |
| 13 | **Logs e monitoramento** | **Bloqueador para produção** | Apenas `actuator` + `micrometer-registry-prometheus` no backend. **Não há stack de monitoramento ativa, alertas de queda (uptime) ou coleta centralizada de logs verificada no repositório.** Se a API cair às 2h da manhã, ninguém é avisado. | Configurar monitor de uptime externo (ex.: UptimeRobot/Better Stack) + alertas de erro 5xx/disco cheio/RAM na VPS + retenção rotacionada de logs sem PII. |
| 14 | **Backups** | **Bloqueador para produção** (até a ativação) | Backup semanal cifrado para o Google Drive, retenção máxima de 28 dias, alerta e restauração implementados em `infra/backup/` (ADR-0055). **Porém:** falta instalar na VPS, ver o alerta chegar e restaurar um backup real. A frequência é semanal por decisão do responsável (perda de até 7 dias). | Executar o [runbook](../deploy/backup-e-restauracao.md) e registrar a evidência; repetir o teste de restauração periodicamente. |
| 15 | **CI/CD** | **Pronto** | Workflows `.github/workflows/pull-request.yml`, `deploy.yml` e `sincronizar-env.yml` estruturados, com build, testes e publicação em GHCR. | Confirmar na aba Actions do GitHub (não verificada em execução ao vivo) se todos os checks estão verdes e obrigatórios na branch `main`. |
| 16 | **Manutenção e observabilidade** | **Precisa de melhorias** | ADRs e OpenSpec facilitam muito a manutenção, mas manter **5 clientes simultâneos** (Web, Android, iOS futuro, Desktop Tauri, MCP) por um único desenvolvedor cria risco grave de gargalo operacional. | Priorizar oficialmente **Web (+ PWA) e Android** como canais suportados em produção; marcar Desktop e MCP como "Beta / Avançado" com SLA reduzido. |

---

## 2. Dimensão Comercial e Operacional (14 Itens)

| # | Item | Classificação | Justificativa | Ações Necessárias |
|---|---|---|---|---|
| 1 | **Proposta de valor** | **Precisa de melhorias** | O produto tem valor real (verbas acumuláveis + compartilhamento assimétrico), mas está diluído entre investimentos, MEI, IR e MCP, sem comunicação externa. | Definir frase de posicionamento clara (ex.: *"Planeje o mês por verbas — sozinho ou em casal — com privacidade real"*) e alinhar toda a interface. |
| 2 | **Público-alvo** | **Precisa de melhorias** | Issue #153 já sugere "casais e famílias", mas `sintese.md` mostra zero entrevistas realizadas para validar o perfil pagante real. | Executar 10–15 entrevistas e piloto de 14–30 dias com casais e organizadores reais. |
| 3 | **Posicionamento** | **Precisa de melhorias** | Ainda não diferenciado publicamente frente a bancos gratuitos (Nubank/Itaú) e apps consolidados (Mobills/Organizze). | Posicionar claramente contra a dor de "ver gasto passado no banco" vs. "decidir o futuro por verbas em casal sem entregar senha bancária". |
| 4 | **Diferenciais competitivos** | **Pronto (técnico) / Precisa de melhorias (comunicação)** | Verbas compartilhadas assimétricas com divisão proporcional à renda + ritual de fechamento mensal + privacidade forte + OFX/CSV + voz já existem no código, mas estão escondidos atrás do login. | Destacar os 3 diferenciais principais na landing page com capturas/vídeos reais de 30 segundos. |
| 5 | **Experiência inicial** | **Bloqueador para produção** | `/` abre direto na tela de login (`ProtectedPage`), sem landing page, sem explicação do produto e sem demo/preview. | Construir landing page pública + página de planos + demonstração interativa ou screenshots reais. |
| 6 | **Onboarding** | **Bloqueador para produção** | Não há wizard de primeira configuração; o usuário cai no dashboard vazio diante de 18 rotas e conceitos próprios ("verba", "compromisso", "provisão anual"). | Implementar onboarding em 3 passos (perfil Individual/Casal/MEI → renda → 3 verbas template) e ocultar módulos avançados até ativação. |
| 7 | **Suporte aos usuários** | **Precisa de melhorias** | Existe procedimento interno em `docs/privacy/atendimento-do-titular.md`, mas sem canal institucional dedicado, FAQ/ajuda in-app ou fluxo de reporte de bug. | Criar e-mail institucional (`suporte@...`), página de FAQ/glossário acessível e botão "Reportar problema" no app. |
| 8 | **Modelo de monetização** | **Bloqueador para produção (para cobrança)** | `PremiumAccess` libera tudo; não há gateway de pagamento, checkout, webhooks ou gestão de assinaturas. *(Não bloqueia beta fechado gratuito, mas bloqueia lançamento comercial pago).* | Validar preço com links manuais no beta; depois integrar Stripe/Mercado Pago/Asaas na web. |
| 9 | **Termos de uso** | **Bloqueador para produção** | **Inexistentes no repositório.** Risco jurídico alto em app financeiro que oferece relatório de apoio ao IR, projeção de saldo, cálculo de DAS/MEI e cotações de ações. | Redigir e publicar `/termos` com isenção clara (ferramenta de apoio, não substitui contador/consultor CVM), regras de assinatura/cancelamento e aceite explícito no cadastro. |
| 10 | **Política de privacidade** | **Precisa de melhorias** | Página `/privacidade` e inventário de dados existem (excelente base!), mas o canal público aponta para **Gmail pessoal** (`arthurlopes25072005@gmail.com`) e precisa refletir provedor de e-mail transacional e gateway de pagamento futuros. | Trocar contato para e-mail institucional (`privacidade@seudominio.com.br`) e atualizar lista de operadores de dados antes do lançamento. |
| 11 | **Adequação à LGPD** | **Precisa de melhorias** | Direitos do titular (exportação e exclusão) e minimização de dados estão muito bem implementados no código. Falta formalizar canal institucional, registro de consentimento de Termos/Privacidade com timestamp/versão e revisar retenção de logs/backups. | Registrar versão/data de aceite de Termos/Privacidade no cadastro; documentar retenção de backups no inventário de dados. |
| 12 | **Aquisição de usuários** | **Precisa de melhorias** | Nenhuma estratégia ou canal ativo ainda (zero presença orgânica, sem landing page, sem convite viral otimizado). | Lançar em comunidades qualificadas (TabNews, Reddit BR, grupos de finanças/casais) + fluxo de convite de parceiro(a) pelo WhatsApp. |
| 13 | **Retenção** | **Não foi possível verificar** | Há ótimos mecanismos potenciais no código (ritual de fechamento mensal, alertas de vencimento, lançamento 1-toque/voz, widget Android), mas sem telemetria nem usuários reais não há dados de D1/D7/D30. | Instrumentar métricas mínimas de retenção (eventos anônimos de ativação e fechamento mensal) e acompanhar coorte piloto de 30 dias. |
| 14 | **Estratégia de lançamento** | **Precisa de melhorias** | Não há plano estruturado de lançamento faseado (beta fechado → beta aberto → lançamento pago). | Seguir lançamento em 3 ondas: Beta Fechado (15–30 pessoas/casais) → Beta Aberto com oferta Fundadores → Lançamento Público pago. |

---

## 3. Resumo: Indispensável para Lançamento Inicial vs. Pode Ficar para Depois

### Indispensável ANTES de abrir para usuários externos (Bloqueadores Reais)
1. **Ativar o backup semanal off-site do PostgreSQL (ADR-0055) e testar o restore.**
2. **Monitoramento de uptime + alertas de erro 5xx / disco / RAM.**
3. **E-mail transacional profissional (sair do Gmail SMTP) + e-mail institucional para LGPD/suporte.**
4. **Termos de Uso (`/termos`) + aceite versionado + atualização da Política de Privacidade + definição de licença/visibilidade do repositório.**
5. **Landing page pública (`/`) + Onboarding guiado de 3 passos + módulos avançados (Carteira/MEI/MCP) ocultos por padrão.**
6. **Para cobrança comercial:** Substituição do `PremiumAccess` por billing real (Stripe/Asaas/Mercado Pago) — *para o beta fechado de validação, pode-se usar links de pagamento manuais*.

### Pode Ficar para Depois do Lançamento Inicial
- App iOS nativo (cobrir inicialmente com PWA bem ajustado no Safari).
- Distribuição nativa do Desktop Tauri para Windows/macOS.
- Open Finance via Pluggy/Belvo.
- Bot de WhatsApp.
- Multi-região / Kubernetes / separação em microsserviços.
- Google Play Billing (começar cobrando pela web para preservar 95%+ da margem e evitar complexidade dupla de assinaturas no início).
