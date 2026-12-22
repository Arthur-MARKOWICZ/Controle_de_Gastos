package br.com.controlegastos.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SubscriptionDetectorTest {

    private static final UUID ENVELOPE = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    @Test
    @DisplayName("três meses seguidos geram uma sugestão com valor e dia da última cobrança")
    void threeConsecutiveMonths() {
        List<SubscriptionDetector.Candidate> found = detect(TODAY,
                charge("Netflix", "39.90", "2026-10-10"),
                charge("Netflix", "39.90", "2026-11-11"),
                charge("Netflix", "39.90", "2026-12-10"));

        assertThat(found).singleElement().satisfies(candidate -> {
            assertThat(candidate.envelopeId()).isEqualTo(ENVELOPE);
            assertThat(candidate.description()).isEqualTo("Netflix");
            assertThat(candidate.amount()).isEqualTo(Money.brl("39.90"));
            assertThat(candidate.dayOfMonth()).isEqualTo(10);
            assertThat(candidate.lastChargeDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        });
    }

    @Test
    @DisplayName("o último gasto no mês anterior ainda vale")
    void lastChargeInPreviousMonth() {
        assertThat(detect(TODAY,
                charge("Netflix", "39.90", "2026-09-10"),
                charge("Netflix", "39.90", "2026-10-10"),
                charge("Netflix", "39.90", "2026-11-10"))).hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "só dois meses        | 2026-11-10 30.00; 2026-12-10 30.00",
            "mês pulado           | 2026-09-10 30.00; 2026-10-10 30.00; 2026-12-10 30.00",
            "parou há dois meses  | 2026-08-10 30.00; 2026-09-10 30.00; 2026-10-10 30.00",
            "dias 2 e 20          | 2026-10-02 30.00; 2026-11-20 30.00; 2026-12-02 30.00",
            "dias a 6 de distância| 2026-10-10 30.00; 2026-11-16 30.00; 2026-12-16 30.00",
            "valor triplica       | 2026-10-10 30.00; 2026-11-10 30.00; 2026-12-10 90.00",
            "variação acima de 20%| 2026-10-10 100.00; 2026-11-10 120.01; 2026-12-10 120.01",
            "duas vezes no mês    | 2026-10-10 30.00; 2026-11-10 30.00; 2026-11-11 30.00; 2026-12-10 30.00"
    })
    void criteriaNotMet(String scenario, String history) {
        List<SubscriptionDetector.Charge> charges = new ArrayList<>();
        for (String item : history.split(";")) {
            String[] parts = item.trim().split(" ");
            charges.add(charge("Serviço", parts[1], parts[0]));
        }

        assertThat(SubscriptionDetector.detect(charges, TODAY)).isEmpty();
    }

    @Test
    @DisplayName("limites exatos: 20% de variação e 5 dias de distância ainda contam")
    void exactLimits() {
        assertThat(detect(TODAY,
                charge("Luz", "100.00", "2026-10-10"),
                charge("Luz", "120.00", "2026-11-15"),
                charge("Luz", "120.00", "2026-12-10"))).hasSize(1);
    }

    @Test
    @DisplayName("sem descrição não há sugestão")
    void blankDescription() {
        for (String description : new String[] {null, "   "}) {
            assertThat(detect(TODAY,
                    charge(description, "30.00", "2026-10-10"),
                    charge(description, "30.00", "2026-11-10"),
                    charge(description, "30.00", "2026-12-10"))).isEmpty();
        }
    }

    @Test
    @DisplayName("compra frequente, três vezes em cada mês, não é assinatura")
    void frequentPurchase() {
        List<SubscriptionDetector.Charge> charges = new ArrayList<>();
        for (int month = 10; month <= 12; month++) {
            for (int day : new int[] {3, 10, 17}) {
                charges.add(charge("Mercado", "100.00", "2026-%d-%02d".formatted(month, day)));
            }
        }

        assertThat(SubscriptionDetector.detect(charges, TODAY)).isEmpty();
    }

    @Test
    @DisplayName("mesma descrição em verbas diferentes não se soma")
    void groupsByEnvelope() {
        assertThat(detect(TODAY,
                charge("Netflix", "39.90", "2026-10-10"),
                new SubscriptionDetector.Charge(UUID.randomUUID(), "Netflix", Money.brl("39.90"),
                        LocalDate.of(2026, 11, 10)),
                charge("Netflix", "39.90", "2026-12-10"))).isEmpty();
    }

    @Test
    @DisplayName("cobranças anteriores aos últimos 6 meses são ignoradas")
    void onlyLastSixMonthsCount() {
        assertThat(detect(TODAY,
                charge("Netflix", "5.00", "2026-06-10"),
                charge("Netflix", "5.00", "2026-06-25"),
                charge("Netflix", "39.90", "2026-10-10"),
                charge("Netflix", "39.90", "2026-11-10"),
                charge("Netflix", "39.90", "2026-12-10"))).hasSize(1);
    }

    @Test
    @DisplayName("virada de ano e de mês (dias 31, 28 e 31)")
    void yearAndMonthBoundaries() {
        assertThat(detect(LocalDate.of(2027, 1, 20),
                charge("Netflix", "39.90", "2026-11-10"),
                charge("Netflix", "39.90", "2026-12-10"),
                charge("Netflix", "39.90", "2027-01-10"))).hasSize(1);
        assertThat(detect(LocalDate.of(2027, 4, 1),
                charge("Aluguel", "900.00", "2027-01-31"),
                charge("Aluguel", "900.00", "2027-02-28"),
                charge("Aluguel", "900.00", "2027-03-31"))).hasSize(1);
    }

    @Test
    @DisplayName("a distância entre dias conta a virada do mês: 30 e 2 ficam próximos")
    void daysAcrossMonthTurn() {
        assertThat(detect(TODAY,
                charge("Netflix", "39.90", "2026-10-30"),
                charge("Netflix", "39.90", "2026-11-30"),
                charge("Netflix", "39.90", "2026-12-02"))).hasSize(1);
    }

    @Test
    @DisplayName("a chave da descrição ignora caixa, acentos e espaços repetidos")
    void descriptionKey() {
        assertThat(SubscriptionDetector.descriptionKey("  Ácademia   do   JOÃO ")).isEqualTo("academia do joao");
    }

    private static List<SubscriptionDetector.Candidate> detect(LocalDate today,
                                                              SubscriptionDetector.Charge... charges) {
        return SubscriptionDetector.detect(List.of(charges), today);
    }

    private static SubscriptionDetector.Charge charge(String description, String amount, String date) {
        return new SubscriptionDetector.Charge(ENVELOPE, description, Money.brl(amount), LocalDate.parse(date));
    }
}
