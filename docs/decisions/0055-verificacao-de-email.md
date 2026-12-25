# ADR-0055: Verificação de e-mail da conta

## Status

Aceito

## Data

2026-12-24

## Contexto

O convite para uma verba compartilhada exige e-mail verificado, mas só a
redefinição de senha gravava a verificação: quem acabava de se cadastrar, com
senha ou login social, não podia ser convidado. Restringem a decisão o ADR-0005
(autenticação), o ADR-0018 (envio de e-mail) e o ADR-0020 (login social).

## Decisão

- O cadastro por senha envia um link após o commit, fora da thread da
  requisição (`applicationTaskExecutor`): nem a resposta nem o tempo dela mudam
  se o e-mail já existia, e uma falha de envio não desfaz o cadastro. Um envio
  pendente se perde se o processo cair; o reenvio cobre.
- Token aleatório de 256 bits, **válido por 24 horas**, de uso único, substituído
  pelo seguinte; só o hash é persistido, em tabela própria
  (`email_verification_token`). O token vai no fragmento da URL
  (`/verificar-email#token=...`).
- `POST /api/v1/auth/email-verification` (reenvio, `202`) e
  `POST /api/v1/auth/email-verification/confirm` (`204`, ou `400`
  `EMAIL_VERIFICATION_INVALID`), **ambos autenticados**. A confirmação exige a
  sessão da conta dona do token: sem isso, quem cadastrasse o e-mail de outra
  pessoa seria verificado pelo clique dela.
- Reenvio limitado a 5 pedidos por conta e 5 por IP a cada 15 minutos.
- O login continua liberado sem confirmação.
- Login social: a conta nasce verificada quando o provedor confirma o e-mail
  (`email_verified` no Google; o GitHub só expõe e-mail público já verificado).
- **Contas existentes:** a migração `V52` marca as contas sem senha cujo e-mail é
  igual ao do provedor. As demais usam o reenvio em `/conta/seguranca`.
- O envio usa o mesmo interruptor e a mesma URL pública da redefinição de senha
  (`AUTH_PASSWORD_RESET_MAIL_ENABLED`, `AUTH_PUBLIC_APP_URL` em `https`).

## Alternativas consideradas

- Reusar `password_reset_token` com uma coluna de finalidade: um erro ali
  permitiria trocar a senha com um link de confirmação.
- Confirmar sem sessão: ver acima.

## Consequências

- Android e desktop não têm tela própria; o link abre na Web.
- Em produção sem envio configurado, cadastro e login funcionam, mas ninguém
  recebe o link.
