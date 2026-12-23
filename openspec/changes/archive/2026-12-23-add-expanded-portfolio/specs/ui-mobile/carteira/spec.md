## ADDED Requirements

### Requirement: Carteira manages the new products
A carteira no Android SHALL permitir cadastrar, listar e excluir Tesouro, LCI, LCA, depósitos de poupança, lotes de FII e proventos, com estados de carregamento, vazio e erro, rótulos acessíveis e a data do preço do Tesouro.

#### Scenario: Add a Treasury position
- **WHEN** o titular escolhe um título do catálogo e salva quantidade, preço e data
- **THEN** a posição aparece com valor atual e data do preço

#### Scenario: Save fails
- **WHEN** a API recusa o cadastro
- **THEN** a tela mostra o erro e mantém o que foi digitado

### Requirement: Carteira shows net values, comparison and history
A carteira no Android SHALL mostrar bruto e líquido rotulados como estimativa, o simulador de comparação e a evolução mensal (com alternativa textual ao gráfico). Os textos MUST NOT recomendar nem destacar produtos.

#### Scenario: Premium denied
- **WHEN** a API nega o acesso premium
- **THEN** o bruto continua e o líquido, a comparação e a evolução informam que o recurso não está disponível

#### Scenario: History just started
- **GIVEN** só um mês gravado
- **THEN** a tela mostra esse mês e explica que o histórico começa na implantação
