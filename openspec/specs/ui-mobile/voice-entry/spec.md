# ui-mobile/voice-entry Specification

## Purpose
Permite à pessoa autenticada ditar um gasto no Android e revisar a folha de lançamento já preenchida antes de confirmar.

## Requirements

### Requirement: Ditado preenche a folha sem gravar
O aplicativo Android SHALL oferecer "Gasto por voz" na folha de gasto, usando o reconhecedor de fala do sistema em pt-BR. O resultado MUST apenas preencher a folha; o lançamento só é enviado após confirmação explícita.

#### Scenario: Frase completa
- **GIVEN** a pessoa tem a verba "Mercado" e hoje é 2026-12-23
- **WHEN** ela dita "gastei 32 no mercado"
- **THEN** a folha mostra verba "Mercado", valor "32.00" e data de hoje
- **AND** nenhum lançamento é enviado antes de confirmar

#### Scenario: Ditado cancelado ou sem reconhecedor
- **WHEN** a pessoa cancela o ditado ou o aparelho não tem reconhecedor de fala
- **THEN** a folha continua utilizável por digitação
- **AND** o app informa quando a voz não está disponível

#### Scenario: Sem sessão
- **GIVEN** não há sessão
- **WHEN** a voz é pedida por um atalho
- **THEN** o app pede autenticação e não abre o ditado antes disso

#### Scenario: Terceiro sem acesso à verba
- **GIVEN** existe uma verba de outra pessoa que não é compartilhada com quem dita
- **WHEN** a frase cita o nome dela
- **THEN** ela não é selecionada

### Requirement: Valor interpretado
A interpretação SHALL reconhecer o valor em BRL dito em algarismos ou por extenso até 999 reais, com centavos, e MUST deixar o valor vazio quando não identificar um valor positivo.

#### Scenario: Formas de dizer o valor
- **WHEN** a frase é "32,50 no mercado", "R$ 32 e 50 centavos no mercado" ou "trinta e dois reais e cinquenta no mercado"
- **THEN** o valor é respectivamente "32.50", "32.50" e "32.50"

#### Scenario: Sem valor
- **WHEN** a frase é "gastei no mercado"
- **THEN** a folha abre com a verba preenchida e o valor vazio

### Requirement: Valor ambíguo ou fora do limite
A interpretação SHALL deixar o valor vazio quando a frase tiver "mil" fora do nome de uma verba, ou mais de um número e nenhum "reais" nem "R$". MUST NOT inventar centavos: sem a palavra "centavos", "um"/"uma" ou um número seguido de "real"/"reais" ou de palavra que não seja local ou data não vira centavos. Havendo mais de um valor em reais, vale o primeiro.

#### Scenario: Acima de 999
- **WHEN** a frase é "mil e duzentos reais no mercado"
- **THEN** a verba é preenchida e o valor fica vazio

#### Scenario: Sem centavos inventados
- **WHEN** a frase é "gastei 20 reais e um pão na padaria" ou "30 reais e 2 reais de gorjeta"
- **THEN** o valor é respectivamente "20.00" e "30.00"

#### Scenario: Quantidade e preço sem "reais"
- **WHEN** a frase é "2 pizzas por 80"
- **THEN** o valor fica vazio

### Requirement: Verba interpretada
A interpretação SHALL casar o nome de uma verba de gasto da pessoa (própria ou compartilhada com ela), sem diferenciar acentos ou maiúsculas, preferindo o nome mais longo. Sem correspondência única, MUST selecionar "Sem categoria" e levar o trecho do local para a descrição.

#### Scenario: Participante dita em verba compartilhada
- **GIVEN** a pessoa participa da verba "Casa" de outra pessoa
- **WHEN** ela dita "80 reais na casa"
- **THEN** a folha seleciona "Casa"

#### Scenario: Nenhuma verba corresponde
- **WHEN** ela dita "45 na farmácia" sem verba "Farmácia"
- **THEN** a folha seleciona "Sem categoria" com descrição "farmácia"

### Requirement: Data relativa interpretada
A interpretação SHALL entender "hoje", "ontem", "anteontem", "dia N" e dia da semana (o mais recente), em America/Sao_Paulo. Sem data dita, MUST usar hoje. A folha abre no mês da data interpretada e nunca propõe data futura.

#### Scenario: Ontem na virada do mês
- **GIVEN** hoje é 2026-12-01
- **WHEN** a frase termina em "ontem"
- **THEN** a data é 2026-11-30 e a folha mostra novembro de 2026

#### Scenario: Dia da semana
- **GIVEN** hoje é quarta-feira, 2026-12-23
- **WHEN** ela dita "20 no almoço sexta"
- **THEN** a data é 2026-12-18

#### Scenario: Dia do mês ainda não chegado
- **GIVEN** hoje é 2026-12-23
- **WHEN** ela dita "50 no mercado dia 28"
- **THEN** a data é 2026-11-28

### Requirement: Fala não é guardada nem registrada
O aplicativo MUST NOT gravar áudio nem persistir ou registrar em log a transcrição, e SHALL NOT pedir a permissão de microfone.

#### Scenario: Depois do ditado
- **WHEN** a folha é preenchida ou fechada
- **THEN** nenhum áudio ou transcrição fica no armazenamento do app nem nos logs
