package br.com.controlegastos.envelopes.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Regras de domínio da verba de viagem (spec envelopes/travel-envelope). */
class TravelEnvelopeTest {

    private static final Instant NOW = Instant.parse("2027-01-05T12:00:00Z");
    private static final LocalDate START = LocalDate.of(2027, 1, 20);
    private static final LocalDate END = LocalDate.of(2027, 2, 5);

    private static Envelope travel(EnvelopeCurrency currency, String planned) {
        return Envelope.createTravel(UUID.randomUUID(), "Europa", currency,
                planned == null ? null : Money.brl(planned), START, END, NOW);
    }

    private static Envelope limit() {
        return Envelope.create(UUID.randomUUID(), "Mercado", EnvelopePurpose.LIMIT, Money.brl("400.00"), NOW);
    }

    @Test
    @DisplayName("viagem guarda moeda, planejado e datas, com base zero")
    void criaViagemCompleta() {
        Envelope envelope = travel(EnvelopeCurrency.EUR, "1500.00");

        assertThat(envelope.purpose()).isEqualTo(EnvelopePurpose.TRAVEL);
        assertThat(envelope.currency()).isEqualTo(EnvelopeCurrency.EUR);
        assertThat(envelope.plannedAmount()).isEqualTo(Money.brl("1500.00"));
        assertThat(envelope.startDate()).isEqualTo(START);
        assertThat(envelope.endDate()).isEqualTo(END);
        assertThat(envelope.baseAmount()).isEqualTo(Money.zero());
        assertThat(envelope.splitMode()).isEqualTo(SplitMode.EQUAL);
    }

    @Test
    @DisplayName("planejado e datas são opcionais e independentes")
    void opcionais() {
        Envelope onlyEnd = Envelope.createTravel(UUID.randomUUID(), "Bahia", EnvelopeCurrency.BRL, null, null, END, NOW);

        assertThat(onlyEnd.plannedAmount()).isNull();
        assertThat(onlyEnd.startDate()).isNull();
        assertThat(onlyEnd.endDate()).isEqualTo(END);
    }

    @Test
    @DisplayName("planejado zero ou negativo é recusado; o máximo do contrato é aceito")
    void bordasDoPlanejado() {
        assertThatIllegalArgumentException().isThrownBy(() -> travel(EnvelopeCurrency.BRL, "0.00"));
        assertThatIllegalArgumentException().isThrownBy(() -> travel(EnvelopeCurrency.BRL, "-0.01"));
        assertThat(travel(EnvelopeCurrency.BRL, "99999999999999999.99").plannedAmount())
                .isEqualTo(Money.brl("99999999999999999.99"));
    }

    @Test
    @DisplayName("fim antes do início é recusado; viagem de um dia é aceita")
    void ordemDasDatas() {
        assertThatIllegalArgumentException().isThrownBy(() -> Envelope.createTravel(
                UUID.randomUUID(), "Europa", EnvelopeCurrency.EUR, null, END, START, NOW));
        assertThat(Envelope.createTravel(UUID.randomUUID(), "Bate e volta", EnvelopeCurrency.BRL, null, START, START, NOW)
                .endDate()).isEqualTo(START);
    }

    @Test
    @DisplayName("viagem não vira outro propósito e outro propósito não vira viagem")
    void propositoImutavel() {
        Envelope travel = travel(EnvelopeCurrency.BRL, null);
        Envelope limit = limit();

        assertThatIllegalArgumentException().isThrownBy(() -> travel.changePurpose(EnvelopePurpose.LIMIT));
        assertThatIllegalArgumentException().isThrownBy(() -> limit.changePurpose(EnvelopePurpose.TRAVEL));

        assertThat(travel.purpose()).isEqualTo(EnvelopePurpose.TRAVEL);
        assertThat(limit.purpose()).isEqualTo(EnvelopePurpose.LIMIT);
    }

    @Test
    @DisplayName("viagem recusa alocação de patrimônio e valor-base")
    void semPatrimonioNemBase() {
        Envelope envelope = travel(EnvelopeCurrency.BRL, null);

        assertThatIllegalArgumentException().isThrownBy(() -> envelope.markWealthAllocation(true));
        assertThatIllegalArgumentException().isThrownBy(() -> envelope.changeBaseAmount(Money.brl("100.00")));

        assertThat(envelope.wealthAllocation()).isFalse();
        assertThat(envelope.baseAmount()).isEqualTo(Money.zero());
    }

    @Test
    @DisplayName("divisão proporcional é recusada e nenhuma regra muda")
    void semDivisaoProporcional() {
        Envelope envelope = travel(EnvelopeCurrency.EUR, null);
        envelope.changeSharingRules(SplitMode.EQUAL, Money.brl("100.00"));

        assertThatIllegalArgumentException().isThrownBy(
                () -> envelope.changeSharingRules(SplitMode.INCOME_PROPORTIONAL, Money.brl("50.00")));

        assertThat(envelope.splitMode()).isEqualTo(SplitMode.EQUAL);
        assertThat(envelope.approvalThreshold()).isEqualTo(Money.brl("100.00"));
    }

    @Test
    @DisplayName("só verba em BRL conta nos totais em reais, seja viagem ou não")
    void contaNosTotaisEmReais() {
        assertThat(limit().currency()).isEqualTo(EnvelopeCurrency.BRL);
        assertThat(limit().countsInBrlTotals()).isTrue();
        assertThat(travel(EnvelopeCurrency.BRL, null).countsInBrlTotals()).isTrue();
        assertThat(travel(EnvelopeCurrency.EUR, null).countsInBrlTotals()).isFalse();
    }

    @Test
    @DisplayName("viagem não compete com a renda, mesmo com planejado")
    void naoReservaRenda() {
        assertThat(MonthlyCommittedAllocation.totalFor(
                List.of(limit(), travel(EnvelopeCurrency.BRL, "3000.00")), YearMonth.of(2027, 1)))
                .isEqualTo(Money.brl("400.00"));
    }
}
