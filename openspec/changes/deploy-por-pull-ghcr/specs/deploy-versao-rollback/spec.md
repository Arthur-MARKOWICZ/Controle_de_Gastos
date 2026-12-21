## ADDED Requirements

### Requirement: Registro da versão implantada
`registrar-versao.sh <sha12>` MUST registrar a versão em `.current`, mover a anterior para `.previous` e manter apenas as 3 imagens mais recentes por serviço (`controle-gastos-backend`, `controle-gastos-web`), sem remover `latest`, a versão atual nem a anterior. A retenção MUST consultar apenas o repositório local `controle-gastos-<serviço>`; imagens `ghcr.io/...` e de outros projetos MUST NOT ser removidas (a tag do GHCR é removida pelo puxador após o retag).

#### Scenario: Nova versão
- **GIVEN** `.current` é `aaaaaaaaaaaa`
- **WHEN** `registrar-versao.sh bbbbbbbbbbbb` roda
- **THEN** `.previous` é `aaaaaaaaaaaa` e `.current` é `bbbbbbbbbbbb`

#### Scenario: SHA malformado
- **WHEN** o argumento não tem 12 hexadecimais minúsculos
- **THEN** o script sai com 2, sem alterar arquivos nem chamar o Docker

### Requirement: Rollback para a versão anterior
`rollback.sh [sha12]` MUST recriar `backend` e `web` a partir de imagens já presentes na VPS, sem build e sem rede, aguardar os health checks (`http://127.0.0.1:8083/actuator/health/readiness` e `http://127.0.0.1:3000/`) e só então atualizar o registro; MUST avisar que migrations Flyway não são revertidas.

#### Scenario: Volta para a anterior
- **GIVEN** `.current` é `bbb…` e `.previous` é `aaa…`
- **WHEN** `rollback.sh` roda e o health passa
- **THEN** `.current` é `aaa…` e `.previous` é `bbb…`

#### Scenario: Versão inexistente
- **WHEN** a imagem da versão alvo não existe na VPS
- **THEN** o script sai com 1 nomeando a imagem e nenhum container é alterado

#### Scenario: Sem versão anterior
- **WHEN** `.previous` não existe e nenhum SHA é informado
- **THEN** o script sai com 1 pedindo o SHA e nada é alterado

#### Scenario: Containers em latest (convivência com o SSH)
- **WHEN** os containers rodam `latest` (ou tag ilegível) e nenhum SHA é informado
- **THEN** o script sai com 1 explicando que `.current` não reflete o que roda e pedindo `rollback.sh <sha>`, sem alterar nada

#### Scenario: Health falha após o rollback
- **WHEN** o health não responde
- **THEN** o script sai com 1 e o registro `.current`/`.previous` permanece como estava
