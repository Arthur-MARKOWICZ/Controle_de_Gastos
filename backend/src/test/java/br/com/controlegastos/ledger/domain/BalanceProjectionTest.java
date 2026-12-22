package br.com.controlegastos.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Calculadora pura da projeção (spec ledger/balance-projection). */
class BalanceProjectionTest {

    private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

    @Test
    @DisplayName("LIMIT e FIXED pesam o maior entre o valor-base e as recorrências")
    void saidaDaVerba() {
        assertThat(BalanceProjection.envelopeOutflow(money("1800.00"), money("2000.00"))).isEqualTo(money("2000.00"));
        assertThat(BalanceProjection.envelopeOutflow(money("1500.00"), money("0.00"))).isEqualTo(money("1500.00"));
    }

    @Test
    @DisplayName("gasto anual provisiona um doze avos arredondado para cima")
    void provisaoAnual() {
        assertThat(BalanceProjection.annualOutflow(money("1000.00"))).isEqualTo(money("83.34"));
        assertThat(BalanceProjection.annualOutflow(money("1200.00"))).isEqualTo(money("100.00"));
    }

    @Test
    @DisplayName("saldo em 12 e 24 meses parte do guardado e soma a sobra")
    void cenarioBase() {
        var scenario = BalanceProjection.project(money("5000.00"), money("3583.34"),
                List.of(goal("6000.00", "3000.00", "0.00", "0.00")), DECEMBER);

        assertThat(scenario.monthlySurplus()).isEqualTo(money("1416.66"));
        assertThat(scenario.balance12()).isEqualTo(money("19999.92"));
        assertThat(scenario.balance24()).isEqualTo(money("36999.84"));
    }

    @Test
    @DisplayName("sobra negativa gera saldo negativo")
    void sobraNegativa() {
        var scenario = BalanceProjection.project(money("1000.00"), money("1200.00"), List.of(), DECEMBER);

        assertThat(scenario.monthlySurplus()).isEqualTo(money("-200.00"));
        assertThat(scenario.balance12()).isEqualTo(money("-2400.00"));
        assertThat(scenario.balance24()).isEqualTo(money("-4800.00"));
    }

    @Test
    @DisplayName("aporte adicional antecipa a meta sem mudar o saldo total")
    void aporteAdicional() {
        var baseline = BalanceProjection.project(money("1000.00"), money("0.00"),
                List.of(goal("6000.00", "3000.00", "250.00", "0.00")), DECEMBER);
        var scenario = BalanceProjection.project(money("1000.00"), money("0.00"),
                List.of(goal("6000.00", "3000.00", "250.00", "250.00")), DECEMBER);

        assertThat(baseline.goals().getFirst().reachMonth()).isEqualTo(YearMonth.of(2027, 11));
        assertThat(scenario.goals().getFirst().reachMonth()).isEqualTo(YearMonth.of(2027, 5));
        assertThat(scenario.goals().getFirst().monthlyContribution()).isEqualTo(money("500.00"));
        assertThat(scenario.goals().getFirst().balance12()).isEqualTo(money("9000.00"));
        assertThat(scenario.goals().getFirst().balance24()).isEqualTo(money("15000.00"));
        assertThat(scenario.balance12()).isEqualTo(baseline.balance12());
        assertThat(scenario.balance24()).isEqualTo(baseline.balance24());
    }

    @Test
    @DisplayName("divisão inexata do que falta arredonda os meses para cima")
    void mesesArredondadosParaCima() {
        var scenario = BalanceProjection.project(money("1000.00"), money("0.00"),
                List.of(goal("1000.00", "0.00", "333.33", "0.00")), DECEMBER);

        assertThat(scenario.goals().getFirst().reachMonth()).isEqualTo(YearMonth.of(2027, 3));
    }

    @Test
    @DisplayName("sem aporte não há mês previsto; já atingida informa o mês corrente")
    void semAporteEAtingida() {
        var scenario = BalanceProjection.project(money("1000.00"), money("0.00"), List.of(
                goal("6000.00", "10.00", "0.00", "0.00"),
                goal("500.00", "500.00", "0.00", "0.00")), DECEMBER);

        assertThat(scenario.goals().get(0).reachMonth()).isNull();
        assertThat(scenario.goals().get(1).reachMonth()).isEqualTo(DECEMBER);
    }

    @Test
    @DisplayName("aportes acima da sobra deixam o valor livre negativo")
    void aportesAcimaDaSobra() {
        var scenario = BalanceProjection.project(money("100.00"), money("0.00"),
                List.of(goal("6000.00", "0.00", "200.00", "50.00")), DECEMBER);

        assertThat(scenario.freeAfterContributions()).isEqualTo(money("-150.00"));
        assertThat(scenario.balance12()).isEqualTo(money("1200.00"));
    }

    private static BalanceProjection.Goal goal(String target, String available, String recurring, String extra) {
        return new BalanceProjection.Goal(UUID.randomUUID(), "Viagem", money(target), money(available),
                money(recurring), money(extra));
    }

    private static Money money(String amount) {
        return Money.brl(amount);
    }
}
