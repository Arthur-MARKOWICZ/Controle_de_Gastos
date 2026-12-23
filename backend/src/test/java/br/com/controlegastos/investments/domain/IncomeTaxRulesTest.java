package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** IOF e IR (specs investments/net-yield e investments/investment-income). */
class IncomeTaxRulesTest {

    @ParameterizedTest(name = "{0} dias: IR {1}")
    @CsvSource({"180,225.00", "181,200.00", "360,200.00", "361,175.00", "720,175.00", "721,150.00"})
    void regressiveBracketBoundaries(long days, String incomeTax) {
        var taxes = IncomeTaxRules.fixedIncome(Money.brl("1000.00"), days);

        assertThat(taxes.iof()).isEqualTo(Money.zero());
        assertThat(taxes.incomeTax()).isEqualTo(Money.brl(incomeTax));
    }

    @ParameterizedTest(name = "{0} dias: IOF {1}, IR {2}")
    @CsvSource({"1,96.00,0.90", "15,50.00,11.25", "29,3.00,21.82", "30,0.00,22.50"})
    void iofBelowThirtyDaysComesBeforeIncomeTax(long days, String iof, String incomeTax) {
        var taxes = IncomeTaxRules.fixedIncome(Money.brl("100.00"), days);

        assertThat(taxes.iof()).isEqualTo(Money.brl(iof));
        assertThat(taxes.incomeTax()).isEqualTo(Money.brl(incomeTax));
    }

    @ParameterizedTest
    @CsvSource({"0.00,1", "0.00,400", "-50.00,1", "-50.00,400"})
    void nonPositiveYieldPaysNothing(String yield, long days) {
        var taxes = IncomeTaxRules.fixedIncome(Money.brl(yield), days);

        assertThat(taxes.iof()).isEqualTo(Money.zero());
        assertThat(taxes.incomeTax()).isEqualTo(Money.zero());
    }

    @ParameterizedTest(name = "emissão {0}: IR {1}")
    @CsvSource({"2026-12-31,0.00", "2027-01-01,50.00"})
    void lciAndLcaDependOnTheIssueDate(String issueDate, String incomeTax) {
        var taxes = IncomeTaxRules.lciLca(Money.brl("1000.00"), LocalDate.parse(issueDate));

        assertThat(taxes.iof()).isEqualTo(Money.zero());
        assertThat(taxes.incomeTax()).isEqualTo(Money.brl(incomeTax));
    }

    @ParameterizedTest
    @CsvSource({"0.00", "-10.00"})
    void lciWithoutPositiveYieldPaysNothing(String yield) {
        assertThat(IncomeTaxRules.lciLca(Money.brl(yield), LocalDate.parse("2027-01-01")).incomeTax())
                .isEqualTo(Money.zero());
    }

    // gross, data, soma de dividendos da empresa no mês, imposto
    @ParameterizedTest(name = "{0} {1} em {2} (mês {3}): {4}")
    @CsvSource({
            "JCP,100.00,2025-12-31,0.00,15.00",
            "JCP,100.00,2026-01-01,0.00,17.50",
            "DIVIDEND,50000.00,2026-03-10,50000.00,0.00",
            "DIVIDEND,50000.01,2026-03-10,50000.01,5000.00",
            "DIVIDEND,60000.00,2026-01-01,60000.00,6000.00",
            "DIVIDEND,30000.00,2026-03-10,60000.00,3000.00",
            "DIVIDEND,60000.00,2025-12-31,60000.00,0.00",
            "FII_INCOME,60000.00,2026-03-10,0.00,0.00",
            "AMORTIZATION,60000.00,2026-03-10,0.00,0.00"})
    void investmentIncomeFollowsItsType(IncomeType type, String gross, String paidOn, String monthTotal,
                                        String tax) {
        assertThat(IncomeTaxRules.investmentIncome(
                type, Money.brl(gross), LocalDate.parse(paidOn), Money.brl(monthTotal)))
                .isEqualTo(Money.brl(tax));
    }
}
