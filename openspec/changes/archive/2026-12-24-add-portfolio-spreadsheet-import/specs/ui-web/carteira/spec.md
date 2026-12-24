# Spec Delta

## ADDED Requirements

### Requirement: Hub offers spreadsheet import
A web SHALL mostrar o botão Importar no hub e no estado vazio da Carteira. Ele abre um diálogo com
os passos numerados: baixar o modelo; (opcional) exportar Movimentação e Negociação em
investidor.b3.com.br (até 12 meses por arquivo); copiar só os lotes; salvar e enviar; conferir e
confirmar. MUST dizer que não pedimos senha da B3 nem da corretora.

#### Scenario: Open from the empty portfolio
- **GIVEN** carteira vazia
- **WHEN** o usuário aciona Importar
- **THEN** o diálogo mostra os passos, o aviso sobre senha, o download do modelo e a escolha de arquivo

### Requirement: Import is reviewed before saving
O diálogo SHALL mostrar a prévia e só gravar após confirmação. Linhas novas vêm marcadas,
duplicadas desmarcadas com aviso (podem ser marcadas) e rejeitadas com o motivo, sem marcação.
Após confirmar, o resumo MUST ser atualizado. Controles e situações MUST funcionar com teclado e
leitor de tela.

#### Scenario: Confirm the preview
- **WHEN** o usuário confirma as linhas marcadas
- **THEN** a tela informa quantos lotes foram criados e o hub os reflete

#### Scenario: File refused
- **WHEN** a API recusa o arquivo
- **THEN** o diálogo mostra o motivo e permite escolher outro
