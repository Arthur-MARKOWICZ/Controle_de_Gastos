# Verificação pós-deploy

O deploy é por pull ([ADR-0041](../decisions/0041-deploy-por-pull-do-ghcr.md)):
o workflow publica no GHCR e a VPS puxa em seguida. Workflow verde não basta.

## Depois de um merge na `main`

- [ ] Workflow **Validar e implantar aplicação** verde no commit:

  ```bash
  gh run list --workflow deploy.yml --limit 1
  ```

- [ ] Deployment `production` no mesmo commit, com estado `success` (pode levar
  alguns minutos):

  ```bash
  gh api 'repos/{owner}/{repo}/deployments?environment=production&per_page=1' --jq '.[0] | "\(.id) \(.sha[0:12])"'
  ```

  ```bash
  gh api 'repos/{owner}/{repo}/deployments/<ID>/statuses' --jq '.[0] | "\(.state) \(.description)"'
  ```

- [ ] HTTPS público responde (web `200`; API sem login `401`):

  ```bash
  curl -s -o /dev/null -w '%{http_code}\n' https://<DOMINIO>/
  ```

  ```bash
  curl -s -o /dev/null -w '%{http_code}\n' https://<DOMINIO>/api/v1/users/me
  ```

- [ ] Na VPS, containers no ar, na versão esperada e saudáveis:

  ```bash
  cat /srv/controle-gastos/.current
  docker compose --project-name controle-gastos -f /srv/controle-gastos/compose.yaml ps
  curl --fail --retry 30 --retry-delay 2 --retry-all-errors http://127.0.0.1:8083/actuator/health/readiness
  ```

## Depois de rotacionar um secret

1. Rode **Sincronizar env de produção** na `main` e confira o run verde.
2. Recrie os containers: o puxador só age quando há versão nova. Na VPS, como
   `deploy` (o hook aplica a senha atual do PostgreSQL):

   ```bash
   cd /srv/controle-gastos && (. ./runtime.env && v=$(cat .current) && ./deploy-hook.sh pre-up "$v" && APP_VERSION="$v" docker compose --project-name controle-gastos -f compose.yaml up -d --no-deps --no-build --pull never --force-recreate --wait backend web)
   ```

3. Repita a verificação de HTTPS e saúde acima. O `--wait` não espera o Spring
   subir (o backend não tem healthcheck): `502` nos primeiros segundos é normal.

`AUTH_TOTP_ENCRYPTION_KEY` não se rotaciona assim: exige migrar os segredos
TOTP já cifrados (ver [ADR-0019](../decisions/0019-mfa-totp.md)).
