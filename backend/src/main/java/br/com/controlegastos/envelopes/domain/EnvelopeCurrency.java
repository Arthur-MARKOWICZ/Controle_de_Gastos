package br.com.controlegastos.envelopes.domain;

/** Moedas aceitas em viagem (ADR-0056): lista fechada, só ISO 4217 com duas casas decimais. */
public enum EnvelopeCurrency {
    BRL("R$"),
    USD("US$"),
    EUR("€"),
    GBP("£"),
    ARS("ARS"),
    UYU("UYU"),
    PEN("PEN"),
    COP("COP"),
    MXN("MX$"),
    BOB("BOB"),
    CAD("CA$"),
    AUD("AU$"),
    CHF("CHF");

    private final String symbol;

    EnvelopeCurrency(String symbol) {
        this.symbol = symbol;
    }

    public static EnvelopeCurrency parse(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException exception) {
            throw new UnsupportedCurrencyException();
        }
    }

    public String symbol() {
        return symbol;
    }
}
