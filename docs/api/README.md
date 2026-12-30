# Contrato HTTP

O contrato está em [`openapi.yaml`](openapi.yaml), **gerado do código** do
backend (ADR-0037). Não edite o arquivo à mão: rode
`make api-contract-regenerate` após mudar um endpoint e commite o diff;
`make api-contract-check` (e o CI) reprova se o snapshot divergir do código.
Ele cobre todas as operações de `/api/v1`, entre elas cadastro, login,
renovação, logout, conta atual, renda, histórico paginado e exportação de
relatórios. Os downloads exigem `from`, `to`
e `format=csv|xlsx`; o resumo por período aceita `format=pdf|xlsx` e o apoio ao
imposto de renda exige `year` e `format=pdf|xlsx`; eles nunca incluem descrições de gastos, e-mails ou
lançamentos logicamente excluídos.

Regras de evolução:

- prefixar a API com `/api/v1`;
- autenticar por access JWT curto e refresh opaco em cookie protegido;
- autorizar por recurso, nunca apenas por papel global;
- representar dinheiro como string decimal com exatamente duas casas e moeda
  `BRL` (por exemplo, `{"amount":"5000.00","currency":"BRL"}`); em verba de
  viagem, a moeda é a da verba, sem conversão (ADR-0056);
- não expor entidades JPA diretamente;
- usar `application/problem+json` (`ProblemDetail`) com `code` estável, sem
  dados pessoais, stack trace ou detalhes internos.
