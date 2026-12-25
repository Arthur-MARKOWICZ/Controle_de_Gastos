# Spec Delta

## Purpose

Define como falhas na sincronização do ambiente de produção são diagnosticadas e
como um deploy é verificado depois de publicado.

## ADDED Requirements

### Requirement: Falha de conexão orienta o diagnóstico
Quando a sincronização do env esgotar as tentativas de conexão SSH, a mensagem
final SHALL informar que o arquivo da VPS não foi alterado e indicar o que
conferir (porta, host e firewall), sem exibir valores de secrets.

#### Scenario: Porta sem resposta
- **WHEN** todas as tentativas de SSH falham na conexão
- **THEN** o workflow falha, o `runtime.env` anterior permanece e a mensagem cita
  `DEPLOY_PORT`, `DEPLOY_HOST` e o firewall sem imprimir os valores

### Requirement: Checklist de verificação pós-deploy
O repositório SHALL documentar em `docs/deploy/` um checklist para confirmar que
a versão da `main` está em produção e saudável, e o que fazer depois de rotacionar
um secret.

#### Scenario: Deploy conferido
- **WHEN** o operador segue o checklist depois de um merge na `main`
- **THEN** ele confirma o workflow verde, o Deployment `production` com sucesso no
  mesmo commit, os containers saudáveis e a resposta HTTPS pública

#### Scenario: Secret rotacionado
- **WHEN** um secret muda
- **THEN** o checklist manda rodar a sincronização e recriar os containers, porque
  o puxador só age quando há versão nova
