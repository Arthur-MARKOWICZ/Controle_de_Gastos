package br.com.controlegastos.envelopes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Currency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EnvelopeCurrencyTest {

    @Test
    @DisplayName("a lista fechada tem exatamente as treze moedas da spec")
    void listaFechada() {
        assertThat(EnvelopeCurrency.values()).extracting(Enum::name).containsExactlyInAnyOrder(
                "BRL", "USD", "EUR", "GBP", "ARS", "UYU", "PEN", "COP", "MXN", "BOB", "CAD", "AUD", "CHF");
    }

    @Test
    @DisplayName("toda moeda aceita é ISO 4217 com duas casas decimais")
    void duasCasas() {
        assertThat(EnvelopeCurrency.values()).allSatisfy(currency ->
                assertThat(Currency.getInstance(currency.name()).getDefaultFractionDigits()).isEqualTo(2));
    }
}
