# ADR-0052: Reautenticação OAuth (step-up) na exclusão de conta

## Status

Aceito. Complementa o [ADR-0003](0003-privacidade-desde-a-concepcao.md), o
[ADR-0020](0020-login-social-google-e-github.md) e o
[ADR-0023](0023-exclusao-do-titular-e-fks-de-autoria.md).

## Data

2026-12-24

## Contexto

A exclusão do titular (`DELETE /api/v1/privacy/account`) exigia senha. Contas
criadas só com Google ou GitHub não têm senha (`hasPassword == false`) e
ficavam impedidas de exercer o direito de eliminação sem cadastrar uma senha
antes. O ADR-0020 deixou reautenticação (step-up) fora de escopo. A issue #179
pede o fluxo nas interfaces Web e Android, inclusive para login social.

## Decisão

1. **Prova de exclusão.** Contas com senha continuam reautenticando só com
   senha. Contas sem senha reautenticam pelo provedor já vinculado e recebem
   um `reauthToken` opaco. TOTP/MFA não entra nesta operação.
2. **Finalidade `REAUTH`.** O `state` OAuth ganha `purpose` (`LOGIN`, `LINK`,
   `REAUTH`) e, em `REAUTH`, o `session_id` da sessão autenticada. O callback
   só aceita a identidade do provedor já vinculada ao mesmo titular; não cria
   conta, não inicia sessão e não vincula provedor.
3. **Prova curta.** O `reauthToken` tem 256 bits, TTL de 5 minutos, uso único,
   só o hash SHA-256 é persistido, e o consumo exige o mesmo `userId` e a
   mesma sessão (`sid`). Rate limit reusa o de callback OAuth no callback e no
   handoff, como no login/vínculo. Falha de `REAUTH` devolve a Web a
   `/configuracoes?reauthError=oauth_failed` e o mobile ao App Link com
   `error=oauth_failed`. O valor bruto não entra em log.
4. **Clientes.** Na Web o início é `POST .../reauth-url` autenticado. No
   Android o mesmo POST devolve a URL para o Custom Tab; o App Link traz
   `reauthCode`, trocado em `POST .../mobile-reauth-handoff` autenticado, sem
   emitir sessão nova.
5. **Modulith.** O módulo `privacy` continua usando apenas
   `AccountClosureService` (`@NamedInterface`) para encerrar a conta.

## Alternativas consideradas

### Obrigar cadastro de senha antes de excluir

- Vantagem: reusa o contrato atual.
- Desvantagem: impede o direito de eliminação de quem nunca teve senha.
- Rejeitada.

### Reusar o access token da sessão como prova

- Vantagem: menos round-trip.
- Desvantagem: sessão sequestrada bastaria para apagar a conta.
- Rejeitada: a exclusão exige autenticação reforçada (ADR-0003).

### Exigir TOTP na exclusão

- Vantagem: segundo fator local.
- Desvantagem: fora do escopo da issue #179; contas sociais podem não ter MFA.
- Rejeitada neste corte.

## Consequências

- `DELETE /api/v1/privacy/account` passa a aceitar `password` ou `reauthToken`.
- Novas colunas/tabelas: `purpose` e `session_id` em states e handoffs;
  `oauth_reauth_proof`.
- O inventário de dados pessoais registra o hash da prova de reautenticação.
- Desktop, MCP e a página `/privacidade` ficam fora deste ADR.

## Referências

- Issue [#179](https://github.com/Arthur-MARKOWICZ/Controle_de_Gastos/issues/179)
- [ADR-0020](0020-login-social-google-e-github.md), [ADR-0023](0023-exclusao-do-titular-e-fks-de-autoria.md)
