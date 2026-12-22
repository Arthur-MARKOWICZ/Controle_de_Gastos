## MODIFIED Requirements

### Requirement: Quotes refresh during trading hours
O sistema SHALL atualizar a cotação de cada ticker distinto presente em algum
lote uma única vez por dia útil, de segunda a sexta, às 18h30 em
America/Sao_Paulo (após o fechamento e o after-market), com horário
configurável. O sistema MUST NOT consultar o provedor durante o pregão e MUST
consultar cada ticker no máximo uma vez por rodada. A cotação gravada MUST
guardar o instante de mercado informado pelo provedor, não o instante da
consulta.

#### Scenario: Refresh updates every held ticker
- **GIVEN** lotes de "PETR4" e "VALE3", de titulares diferentes
- **WHEN** a rodada do fechamento executa e o provedor responde para os dois
- **THEN** as cotações de "PETR4" e "VALE3" passam a ter o novo preço e o instante informado pelo provedor

#### Scenario: Same ticker held by many lots is fetched once
- **GIVEN** três lotes de "PETR4"
- **WHEN** a rodada do fechamento executa
- **THEN** o provedor é consultado uma única vez para "PETR4"

#### Scenario: One run per business day after the close
- **WHEN** a agenda padrão é avaliada de segunda a domingo em America/Sao_Paulo
- **THEN** há uma execução por dia útil às 18h30 e nenhuma no fim de semana nem entre 10h e 18h

#### Scenario: Tickers beyond the budget are cut
- **GIVEN** o limite `max-tickers` é 2 e há lotes de "ABEV3", "PETR4" e "VALE3"
- **WHEN** a rodada do fechamento executa
- **THEN** só "ABEV3" e "PETR4" são consultados, "VALE3" mantém a cotação anterior e o log registra o aviso de orçamento excedido com contagens

## REMOVED Requirements

### Requirement: Missing quotes are fetched outside trading hours
**Reason**: a rodada horária repetia para sempre os tickers que o provedor não conhece e gastava a cota; a rodada do fechamento já consulta todos os tickers com lote, inclusive os sem cotação.
**Migration**: o ticker novo recebe cotação na próxima rodada do fechamento; até lá a listagem o mostra sem cotação. A propriedade `missing-cron` é removida e `trading-cron` passa a `close-cron`.
