# Controle de gastos e verbas

Fundação de um sistema web e móvel para reservar renda em verbas acumuláveis, registrar gastos e compartilhar verbas com autorização explícita.

Leia primeiro [`docs/ideas/fundacao-tecnica.md`](docs/ideas/fundacao-tecnica.md). Agentes de IA devem seguir [`AGENTS.md`](AGENTS.md).

## Arquitetura

```text
web (Next.js) ─────┐
mobile (KMP) ──────┤
desktop (Tauri) ───┼── API Spring Modulith ── PostgreSQL
mcp (stdio) ───────┘          │
                              └── identity: e-mail/senha, JWT e sessões
```

- `backend/`: regras, REST, persistência e integrações.
- `web/`: configuração e relatórios.
- `mobile/`: lançamentos, saldos, alertas, histórico e relatórios.
- `mcp/`: servidor MCP (stdio) cliente da API; ver [ADR-023](docs/decisions/0023-mcp-cliente-rest-stdio.md).
- `desktop/`: cliente desktop (Tauri 2 + Vite/React) da API, com HTTP autenticado no
  processo Rust e refresh no cofre do sistema; ver
  [ADR-0029](docs/decisions/0029-cliente-desktop-tauri.md). Linux é o alvo validável.
- `infra/`: serviços locais e arquivos de deploy.
- `docs/`: intenção, ADRs, privacidade e API.
- `openspec/`: specs vigentes e changes em andamento (spec-driven).

Mudanças de comportamento planejadas com OpenSpec ficam em `openspec/changes/`; as specs aceitas em `openspec/specs/`. No Cursor ou Claude Code: `/openspec-propose`. O CLI é `openspec`. ADRs em `docs/decisions/` continuam a fonte de verdade arquitetural.

## Pré-requisitos

- Docker 29+ e Docker Compose.
- Node.js 24+ e pnpm 11+ para a web.
- JDK 25, ou Docker, para o backend. O `JAVA_HOME` precisa estar no ambiente
  do shell (não só na IDE), senão o hook de pre-commit não consegue rodar o
  Gradle.
- Android Studio com SDK Android para o mobile.
- macOS/Xcode somente quando o alvo iOS for validado.

## Início rápido

1. Instale os hooks de git: `make hooks`.
2. Copie `.env.example` para `.env` e troque as senhas locais.
3. Inicie PostgreSQL: `make infra-up`.
4. Para desenvolvimento fora dos contêineres, inicie somente o PostgreSQL com
   `docker compose up -d postgres`, depois use `./gradlew bootRun` em `backend/`
   e `pnpm dev` em `web/`.
5. Para executar API e web em contêineres locais, use
   `docker compose up --build`. O Compose reconstrói as imagens a partir de
   `backend/` e `web/` antes de recriar os serviços afetados.
6. Abra `mobile/` no Android Studio e execute `androidApp`.

### Ambientes da API no Android

O app escolhe a URL da API em tempo de build, a partir de `mobile/.env`. Copie o
exemplo versionado e ajuste os valores:

```bash
cp mobile/.env.example mobile/.env
```

```properties
API_ENV=local
API_BASE_URL_LOCAL=http://10.0.2.2:8080
API_BASE_URL_PROD=https://<SUBDOMINIO>
```

Alterne entre os ambientes trocando `API_ENV` para `local` ou `prod`. A
precedência é `-PAPI_ENV`/`-PAPI_BASE_URL` na linha de comando, depois o `.env`
e, por fim, o emulador. `mobile/local.properties` serve só para o caminho do
SDK: definir `API_BASE_URL` ali interrompe o build, porque a URL em dois
arquivos deixaria a edição de um deles sem efeito e sem explicação.

Em `prod`, use somente a origem HTTPS, sem porta, caminho, query ou barra final —
por exemplo `https://gastos.exemplo.com`. O build rejeita as demais formas: a API
fica em loopback atrás do Nginx e a porta 8080 não é publicada, conforme o
[runbook de HTTPS](docs/deploy/https-producao.md). Não use placeholders de
configuração do Spring, como `${api_base_url:...}`: o Gradle não os expande e
interrompe o build porque o valor não é uma URL HTTP(S).

O certificado do subdomínio deve ser público e válido. O build release exige uma
URL HTTPS. O build debug libera HTTP apenas para os hosts em
`mobile/androidApp/src/debug/res/xml/network_security_config.xml` — o emulador e
o `localhost`; acrescente ali o IP da sua máquina para testar em aparelho físico
contra a API local.

## Comandos

| Comando | Descrição |
|---|---|
| `make hooks` | Instala os hooks de git do lefthook (uma vez por clone) |
| `make pre-commit` | Roda o conjunto do pre-commit sobre o repositório inteiro |
| `make test` | Executa testes de backend e web |
| `make check` | Executa testes, lint, cobertura e builds verificáveis (backend, web, mcp, mobile Android e desktop só quando `cargo` está no PATH); exige Android SDK |
| `make infra-up` | Inicia PostgreSQL local |
| `make infra-down` | Para a infraestrutura local |
| `cd backend && ./gradlew test` | Testes Java e arquitetura modular |
| `cd backend && ./gradlew unitTest` | Só os testes Java que não usam Docker |
| `cd backend && ./gradlew check` | Suíte completa com relatório e limite de cobertura JaCoCo |
| `make mobile-check` | Testes JVM do `shared` e do `androidApp`, limite Kover e build Android de debug |
| `pnpm test:coverage` (em `web`, `mcp` ou `desktop`) | Testes com relatório e limite de cobertura em `coverage/` |
| `cd web && pnpm test` | Testes unitários da web |
| `cd web && pnpm lint` | Lint da web |
| `cd mcp && pnpm test` | Testes do servidor MCP |
| `cd mcp && pnpm build` | Compila o servidor MCP (stdio) |
| `make e2e` | Jornadas Playwright (desktop e celular) contra a stack do Compose, em projeto isolado |
| `make desktop-test` | Testes do cliente desktop (vitest e `cargo test`) |
| `make desktop-check` | Testes e build verificáveis do cliente desktop |

Sem `cargo` no PATH, `make check` omite o cliente desktop e avisa no terminal;
os demais canais seguem verificados. `make desktop-check` roda vitest, o build do
webview e `cargo test` do crate de sessão (`desktop/session`). O shell Tauri em
`desktop/src-tauri/` precisa das bibliotecas WebKitGTK para compilar e não entra
nessa verificação.

O padrão mínimo de testes (1 caminho feliz, 3 situações indevidas e 3 erros
verificados por unidade) e os limites de cobertura de cada módulo estão no
[ADR-0030](docs/decisions/0030-padrao-minimo-de-testes-e-cobertura.md). iOS
segue não validado sem macOS/Xcode.

### Testes ponta a ponta (E2E)

`make e2e` cria a rede `monitoring` se faltar, sobe PostgreSQL, backend e web no
projeto `controle-gastos-e2e` (sem ler o `.env` e sem tocar no volume de
desenvolvimento), roda `web/e2e/` e derruba tudo com `down -v`. Antes da primeira
execução: `cd web && pnpm install && pnpm exec playwright install chromium`. As
portas 3000, 5432, 8080 e 8083 precisam estar livres: pare a stack de
desenvolvimento antes (no Linux, se só a 5432 estiver ocupada, basta
`POSTGRES_BIND_ADDRESS=127.0.0.2 make e2e`). Em falha, o relatório fica em `web/playwright-report/` e
traces, screenshots e `compose.log` em `web/test-results/`.

O ambiente de teste usa uma chave JWT efêmera e cookie sem `Secure` apenas
porque serve HTTP. Ele não é configuração de produção.

O cadastro por senha envia um link de confirmação de e-mail (24 horas, uso único),
que só vale com a sessão da própria conta; o login funciona sem confirmar e o
reenvio fica em `/conta/seguranca` ([ADR-0053](docs/decisions/0053-verificacao-de-email.md)).
Uma recuperação de senha bem-sucedida também confirma o e-mail e revoga todas as
sessões existentes. O envio exige `AUTH_PASSWORD_RESET_MAIL_ENABLED=true` e
`AUTH_PUBLIC_APP_URL` em `https`. Não abra o cadastro ao público antes
dos requisitos jurídicos e operacionais listados em
[`docs/privacy/requisitos-de-seguranca.md`](docs/privacy/requisitos-de-seguranca.md).
Rotação de chaves, benchmark Argon2id e retenção estão descritos em
[`docs/privacy/operacao-de-autenticacao.md`](docs/privacy/operacao-de-autenticacao.md).

MFA por TOTP é opcional e configurável pela conta autenticada (web em
`/conta/seguranca`, mobile no botão "Segurança" do painel). Além do
`AUTH_JWT_SECRET`, produção exige `AUTH_TOTP_ENCRYPTION_KEY` (32 bytes em
base64, `openssl rand -base64 32`) para cifrar os segredos TOTP; veja
[`docs/decisions/0019-mfa-totp.md`](docs/decisions/0019-mfa-totp.md) e a
rotação dessa chave em
[`docs/privacy/operacao-de-autenticacao.md`](docs/privacy/operacao-de-autenticacao.md).

As chamadas OAuth para Google e GitHub usam timeout de conexão de 3 segundos e
timeout de leitura de 5 segundos. A troca do código de autorização não tem
retry; as tentativas de leitura do perfil aplicam esses mesmos limites.

## Verificações automáticas

Duas camadas, com objetivos diferentes.

**Pre-commit (lefthook).** `lefthook.yml` define os jobs e `make hooks` os instala
em `.git/hooks`. O hook roda apenas lint e testes que não precisam de Docker, e
só para as áreas tocadas pelo commit: mexer somente em `web/` não dispara Gradle.
O lint da web recebe apenas os arquivos em stage. Para pular o hook num commit
específico (por exemplo, um WIP em branch pessoal), use `LEFTHOOK=0 git commit` ou
`git commit --no-verify` — a suíte completa ainda vai rodar no pull request.

| Job | Dispara quando o commit toca | Executa |
|---|---|---|
| `web-lint` | `web/**` (`.ts`, `.tsx`, `.js`, `.jsx`, `.mjs`, `.mts`) | `eslint` nos arquivos em stage |
| `web-test` | `web/**` (fontes, CSS ou JSON) | `pnpm test` |
| `backend-unit-test` | `backend/**` (`.java`, `.kts`, `.properties`, `.sql`, `.yaml`) | `./gradlew unitTest` |
| `mobile-unit-test` | `mobile/**` (`.kt`, `.kts`, `.properties`, `.xml`, `.toml`) | `./gradlew :shared:jvmTest` |

**Pull request (GitHub Actions).** `.github/workflows/pull-request.yml` roda a
suíte inteira em jobs paralelos: backend (incluindo os `*IntegrationTest`
com Testcontainers), web (lint, testes e build), E2E (`make e2e`), mobile (testes compartilhados e
`assembleDebug`) e configuração de produção. É a única camada que valida os
testes de integração, porque eles dependem de Docker e são lentos demais para um
hook de commit.

## Deploy

O GitHub Actions valida o projeto, constrói e transfere as imagens por SSH e
atualiza somente os containers do projeto `controle-gastos`. Em produção,
PostgreSQL, API e web ficam em loopback e um Nginx central da VPS publica cada
aplicativo por subdomínio com Certbot/HTTPS. Consulte o
[`runbook de HTTPS`](docs/deploy/https-producao.md), o
[`ADR-012`](docs/decisions/0012-nginx-central-e-https-por-subdominio.md) e o
[`registro do teste inicial`](docs/deploy/teste-entrega-conteineres.md).

## Backend de renda

O módulo `income` permite configurar a renda do mês corrente, consultar o valor
efetivo em qualquer mês e navegar pelo histórico de alterações. Dinheiro usa
`BigDecimal`/`NUMERIC(19,2)` e strings decimais na API. Consulte o contrato em
[`docs/api/openapi.yaml`](docs/api/openapi.yaml) (gerado do código, ADR-0037) e a decisão em
[`docs/decisions/0006-valores-monetarios-decimais-e-renda-mensal.md`](docs/decisions/0006-valores-monetarios-decimais-e-renda-mensal.md).

## Estado do aplicativo móvel

O Android tem paridade de funcionalidades com a web: painel do mês com seletor
de competência, criação, edição e encerramento de verbas nas cinco naturezas,
lançamento de gastos e aportes, configuração de renda e seu histórico,
histórico de movimentações com edição e exclusão pelo autor do lançamento ou pelo proprietário da verba,
relatórios exportáveis em CSV e XLSX, recuperação de senha, MFA por TOTP e
login social por Google e GitHub.

Compartilhamento assimétrico de verbas (owner convida por e-mail verificado;
participante vê e registra gasto) está na API e nos clientes web/Android
([ADR-0026](docs/decisions/0026-compartilhamento-assimetrico-de-verbas.md)).
Notificações push ainda dependem do projeto Firebase/APNs. Vincular Google ou
GitHub a uma conta já autenticada no Android usa
`POST /api/v1/auth/oauth/{provider}/authorize-url` com o access token do app e
abre o provedor no Custom Tab; o callback ainda redireciona à página web de
segurança — ao voltar, toque em Atualizar na tela Segurança do app.

O login social no aplicativo exige o App Link verificado descrito no
[runbook de HTTPS](docs/deploy/https-producao.md).

## Estado do esqueleto

O alvo Android é a primeira plataforma móvel verificável. O código iOS é preparado no KMP, mas não é considerado testado sem macOS/Xcode. Consulte [`docs/decisions/0004-kmp-android-primeiro.md`](docs/decisions/0004-kmp-android-primeiro.md).

Web e mobile oferecem aparência `Sistema`, `Claro` e `Escuro`. A preferência é
mantida somente no dispositivo, sem sincronização com a API, conforme o
[`ADR-013`](docs/decisions/0013-tema-adaptativo-e-preferencia-local.md).

O computador de desenvolvimento possui apenas a plataforma Android 37, enquanto
o AGP 9.1 declara validação oficial até 36.1. O APK compila, mas essa diferença
deve ser eliminada no ambiente de CI; ela não deve ser escondida por flags de
supressão.

A web permanece no ESLint 9 enquanto os plugins do Next.js 16.2 ainda não
declaram compatibilidade com ESLint 10. A migração deve ser reavaliada junto da
próxima atualização do Next.js; as dependências transitivas com correções de
segurança são fixadas em `web/pnpm-workspace.yaml`.

## Fontes técnicas principais

- Spring Boot: https://docs.spring.io/spring-boot/system-requirements.html
- Spring Modulith: https://docs.spring.io/spring-modulith/reference/
- Next.js: https://nextjs.org/docs/app/getting-started/installation
- Kotlin Multiplatform: https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html
- Spring Security Password Storage: https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html
- Imagem PostgreSQL: https://github.com/docker-library/docs/blob/master/postgres/content.md
- LGPD: https://www.planalto.gov.br/ccivil_03/_ato2015-2018/2018/lei/l13709compilado.htm
