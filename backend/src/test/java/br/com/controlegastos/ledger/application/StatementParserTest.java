package br.com.controlegastos.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.controlegastos.shared.money.Money;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Amostras em src/test/resources/imports são sintéticas. */
class StatementParserTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @Test
    void csvDeExtratoBrasileiroViraGastoSemArredondar() {
        StatementLine line = single("data;descrição;valor\n05/12/2026;Mercado;-1.234,56\n", StatementSource.STATEMENT);

        assertThat(line.occurredAt()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(line.description()).isEqualTo("Mercado");
        assertThat(line.amount()).isEqualTo(Money.brl("1234.56"));
        assertThat(line.ignored()).isFalse();
        assertThat(line.rejectionReason()).isNull();
    }

    @Test
    void compraEmFaturaCsvEValorPositivo() {
        StatementLine line = single("date,title,amount\n2026-12-05,Mercado,45.90\n", StatementSource.CARD);

        assertThat(line.amount()).isEqualTo(Money.brl("45.90"));
        assertThat(line.ignored()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"data;histórico;valor", "date;lançamento;amount", "DATA;Descrição;Valor", "data;title;valor"})
    void reconheceAsVariacoesDeCabecalho(String header) {
        assertThat(single(header + "\n05/12/2026;Mercado;-10,00\n", StatementSource.STATEMENT).amount())
                .isEqualTo(Money.brl("10.00"));
    }

    @Test
    void respeitaAspasComSeparadorEAspasDuplicadas() throws IOException {
        List<StatementLine> lines = parse(sample("extrato.csv"), StatementSource.STATEMENT);

        assertThat(lines).hasSize(3);
        assertThat(lines.get(2).description()).isEqualTo("LOJA EXEMPLO; FILIAL \"CENTRO\"");
        assertThat(lines.get(2).amount()).isEqualTo(Money.brl("1234.56"));
    }

    @Test
    void creditoEmExtratoECreditoEmFaturaSaoIgnorados() throws IOException {
        assertThat(parse(sample("extrato.csv"), StatementSource.STATEMENT))
                .extracting(StatementLine::ignored).containsExactly(false, true, false);
        assertThat(parse(sample("fatura.csv"), StatementSource.CARD))
                .extracting(StatementLine::ignored).containsExactly(false, true, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "05/12/2026;Mercado;-1,234",  // mais de duas casas
            "05/12/2026;Mercado;0,00",
            "31/02/2026;Mercado;-1,00",
            "ontem;Mercado;-1,00",
            "12/12/2026;Mercado;-1,00",   // depois de amanhã
            "05/12/2026;Mercado;abc"})
    void linhaInvalidaERejeitadaComMotivoSemImpedirAsDemais(String invalid) {
        List<StatementLine> lines = parse(
                bytes("data;descrição;valor\n" + invalid + "\n05/12/2026;Padaria;-2,00\n"), StatementSource.STATEMENT);

        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).rejectionReason()).isNotBlank();
        assertThat(lines.get(1).rejectionReason()).isNull();
    }

    @Test
    void dataDeAmanhaEAceita() {
        assertThat(single("data;descrição;valor\n11/12/2026;Mercado;-1,00\n", StatementSource.STATEMENT)
                .rejectionReason()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTF-8", "windows-1252"})
    void leUtf8EWindows1252(String charset) {
        byte[] content = "data;descrição;valor\n05/12/2026;Farmácia São João;-1,00\n".getBytes(Charset.forName(charset));

        assertThat(parse(content, StatementSource.STATEMENT).getFirst().description()).isEqualTo("Farmácia São João");
    }

    @Test
    void leOfxSgml() throws IOException {
        List<StatementLine> lines = parse(sample("extrato-sgml.ofx"), StatementSource.STATEMENT);

        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).occurredAt()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(lines.get(0).description()).isEqualTo("PADARIA FICTICIA");
        assertThat(lines.get(0).amount()).isEqualTo(Money.brl("45.90"));
        assertThat(lines).extracting(StatementLine::ignored).containsExactly(false, true);
    }

    @Test
    void leOfxXmlDeFaturaComSaidaNegativa() throws IOException {
        List<StatementLine> lines = parse(sample("fatura-xml.ofx"), StatementSource.CARD);

        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).description()).isEqualTo("Streaming Inventado");
        assertThat(lines.get(0).amount()).isEqualTo(Money.brl("19.90"));
        assertThat(lines).extracting(StatementLine::ignored).containsExactly(false, true);
    }

    @Test
    void impressaoDigitalDoOfxVemDaContaEDoFitid() {
        String original = fingerprintOfx("CONTA-1", "F1", "PADARIA");

        assertThat(original).matches("[0-9a-f]{64}");
        assertThat(fingerprintOfx("CONTA-1", "F1", "PADARIA EDITADA")).isEqualTo(original);
        assertThat(fingerprintOfx("CONTA-2", "F1", "PADARIA")).isNotEqualTo(original);
        assertThat(fingerprintOfx("CONTA-1", "F2", "PADARIA")).isNotEqualTo(original);
    }

    @Test
    void ofxSemFitidUsaDataValorDescricaoEOrdem() {
        String trn = "<STMTTRN><DTPOSTED>20261201<TRNAMT>-5.00<MEMO>Cafe</STMTTRN>";
        List<StatementLine> lines = parse(bytes("<OFX><ACCTID>X" + trn + trn + "</OFX>"), StatementSource.STATEMENT);

        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).fingerprint()).isNotEqualTo(lines.get(1).fingerprint());
    }

    @Test
    void comprasIdenticasNoMesmoDiaTemImpressoesDistintasEEstaveisNaReexportacao() {
        String row = "05/12/2026;Café;-5,00\n";
        List<StatementLine> first = parse(bytes("data;descrição;valor\n" + row + row), StatementSource.STATEMENT);
        List<StatementLine> again = parse(
                bytes("data;descrição;valor\n" + row + "06/12/2026;Outro;-1,00\n" + row), StatementSource.STATEMENT);

        assertThat(first.get(0).fingerprint()).isNotEqualTo(first.get(1).fingerprint());
        assertThat(List.of(again.get(0).fingerprint(), again.get(2).fingerprint()))
                .containsExactly(first.get(0).fingerprint(), first.get(1).fingerprint());
    }

    @Test
    void numerosDaDescricaoDistinguemTransacoesMasCaixaAcentoEEspacoNao() {
        String header = "data;descrição;valor\n";
        String first = single(header + "05/12/2026;PIX 111;-5,00\n", StatementSource.STATEMENT).fingerprint();

        assertThat(single(header + "05/12/2026;PIX 222;-5,00\n", StatementSource.STATEMENT).fingerprint())
                .isNotEqualTo(first);
        assertThat(single(header + "05/12/2026;píx  111;-5,00\n", StatementSource.STATEMENT).fingerprint())
                .isEqualTo(first);
    }

    @Test
    void descricaoNormalizadaIgnoraMaiusculasAcentosNumerosEEspacos() {
        assertThat(StatementParser.normalizeDescription("FARMÁCIA  X 0412"))
                .isEqualTo(StatementParser.normalizeDescription("farmacia x 0599"))
                .isNotEqualTo(StatementParser.normalizeDescription("farmacia y"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "texto qualquer SEGREDO",
            "a;b;c\n1;SEGREDO;3\n",
            "data;descrição;valor\n",
            "<OFX></OFX>"})
    void arquivoNaoReconhecidoOuSemTransacaoERecusadoSemExporConteudo(String content) {
        assertThatThrownBy(() -> parse(bytes(content), StatementSource.STATEMENT))
                .isInstanceOf(StatementImportException.class)
                .satisfies(e -> assertThat(e.getMessage()).isNotBlank().doesNotContain("SEGREDO"));
    }

    @Test
    void aceitaAte1000TransacoesERecusaAcimaInformandoOLimite() {
        String header = "data;descrição;valor\n";
        String row = "05/12/2026;Café;-5,00\n";

        assertThat(parse(bytes(header + row.repeat(1000)), StatementSource.STATEMENT)).hasSize(1000);
        assertThatThrownBy(() -> parse(bytes(header + row.repeat(1001)), StatementSource.STATEMENT))
                .isInstanceOf(StatementImportException.class)
                .hasMessageContainingAll("1", "000");
    }

    private static String fingerprintOfx(String account, String fitid, String memo) {
        return parse(bytes("<OFX><ACCTID>" + account + "\n<STMTTRN>\n<DTPOSTED>20261201\n<TRNAMT>-5.00\n<FITID>"
                + fitid + "\n<MEMO>" + memo + "\n</STMTTRN>\n</OFX>"), StatementSource.STATEMENT)
                .getFirst().fingerprint();
    }

    private static StatementLine single(String csv, StatementSource source) {
        List<StatementLine> lines = parse(bytes(csv), source);
        assertThat(lines).hasSize(1);
        return lines.getFirst();
    }

    private static List<StatementLine> parse(byte[] content, StatementSource source) {
        return StatementParser.parse(content, source, TODAY);
    }

    private static byte[] bytes(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] sample(String name) throws IOException {
        try (var in = StatementParserTest.class.getResourceAsStream("/imports/" + name)) {
            return in.readAllBytes();
        }
    }
}
