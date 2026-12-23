package br.com.controlegastos.envelopes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Prazo derivado da meta de acumulação (spec envelopes/savings-deadline). */
class SavingsDeadlineTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    @Test
    @DisplayName("aporte mensal é arredondado para cima contando o mês corrente")
    void arredondaParaCima() {
        SavingsDeadline deadline = of("2027-02", "1000.00", "0.00", TODAY);

        assertThat(deadline.targetMonth()).isEqualTo(YearMonth.of(2027, 2));
        assertThat(deadline.status()).isEqualTo(SavingsDeadline.Status.OPEN);
        assertThat(deadline.monthsLeft()).isEqualTo(3);
        assertThat(deadline.monthlyRequired()).isEqualTo(Money.brl("333.34"));
    }

    @Test
    @DisplayName("prazo no mês corrente exige o que falta de uma vez")
    void mesCorrente() {
        SavingsDeadline deadline = of("2026-12", "500.00", "200.00", TODAY);

        assertThat(deadline.monthsLeft()).isEqualTo(1);
        assertThat(deadline.monthlyRequired()).isEqualTo(Money.brl("300.00"));
    }

    @Test
    @DisplayName("alvo atingido exatamente fica REACHED com aporte zero")
    void atingida() {
        SavingsDeadline deadline = of("2027-05", "500.00", "500.00", TODAY);

        assertThat(deadline.status()).isEqualTo(SavingsDeadline.Status.REACHED);
        assertThat(deadline.monthlyRequired()).isEqualTo(Money.zero());
    }

    @Test
    @DisplayName("alvo ultrapassado continua REACHED mesmo com o prazo vencido")
    void atingidaComPrazoPassado() {
        SavingsDeadline deadline = of("2026-10", "500.00", "700.00", TODAY);

        assertThat(deadline.status()).isEqualTo(SavingsDeadline.Status.REACHED);
        assertThat(deadline.monthlyRequired()).isEqualTo(Money.zero());
    }

    @Test
    @DisplayName("prazo passado sem atingir o alvo fica OVERDUE sem aporte")
    void vencida() {
        SavingsDeadline deadline = of("2027-02", "1000.00", "100.00", LocalDate.of(2027, 3, 1));

        assertThat(deadline.status()).isEqualTo(SavingsDeadline.Status.OVERDUE);
        assertThat(deadline.monthsLeft()).isZero();
        assertThat(deadline.monthlyRequired()).isNull();
    }

    private static SavingsDeadline of(String month, String target, String available, LocalDate today) {
        return SavingsDeadline.of(YearMonth.parse(month), Money.brl(target), Money.brl(available), today);
    }
}
