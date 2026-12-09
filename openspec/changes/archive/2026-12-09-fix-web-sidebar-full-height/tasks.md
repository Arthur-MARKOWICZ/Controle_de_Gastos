# Tasks

## 1. Reproduzir e corrigir

- [x] 1.1 Reproduzir na Visão geral em viewport largo (rolar a página e ver a sidebar sair da tela) e confirmar a causa inspecionando `body` (contêiner de rolagem). Verificação: captura ou nota do resultado.
- [x] 1.2 Escrever teste que lê `web/src/app/globals.css` e falha enquanto `html` ou `body` usarem `overflow-x: hidden`. Verificação: o teste falha antes da correção.
- [x] 1.3 Trocar para `overflow-x: clip` em `html, body` em `web/src/app/globals.css`. Verificação: o teste da 1.2 passa e, no navegador, a sidebar permanece do topo ao rodapé ao rolar a Visão geral, sem rolagem horizontal.

## 2. Verificação final

- [x] 2.1 Rodar os testes e o lint da web conforme o README e conferir outras páginas longas (Histórico, Relatórios). Verificação: comandos passam e a sidebar fica fixa nelas.

## Evidência da verificação manual

- App real (web `pnpm dev`, API simulada, viewport 1400x800, página com 2500px extras e rolagem de 1500px) na Visão geral: com `overflow-x: clip` a sidebar ficou em top 0 / bottom 800 e o rodapé em 780; com `overflow-x: hidden` o `body` virou contêiner (`overflow-y: auto`) e a sidebar foi para top -1500. Sem rolagem horizontal nos dois casos.
- Relatórios: sidebar em top 0 / bottom 800 após rolar, sem rolagem horizontal.
- Histórico não carregou com a API simulada (formato de resposta), portanto não foi conferido; usa o mesmo `AppShell` e o mesmo CSS global.
- Não conferido: suporte a `overflow-x: clip` em Safari anterior ao 16.
