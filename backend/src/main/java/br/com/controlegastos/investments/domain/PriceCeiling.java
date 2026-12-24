package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Preço-teto por método escolhido pelo titular e a distância até a cotação (ADR-0054). */
public final class PriceCeiling {

    private static final BigDecimal GRAHAM = new BigDecimal("22.5");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PriceCeiling() {
    }

    public enum Method { MANUAL, BAZIN, GRAHAM }

    public enum Reason { MISSING_DATA, NOT_APPLICABLE }

    public enum Status { BELOW_CEILING, AT_CEILING, ABOVE_CEILING }

    public record Result(Money price, Reason reason) {
    }

    public record Margin(BigDecimal percent, Status status) {
    }

    /** Padrão do titular. */
    public record Setting(Method defaultMethod, BigDecimal bazinYield) {
    }

    /** Ajuste de um ticker; tudo é opcional. */
    public record Asset(Method method, Money manualPrice, Money annualDividendPerShare, BigDecimal bazinYield,
                        BigDecimal lpa, BigDecimal vpa) {

        public static final Asset NONE = new Asset(null, null, null, null, null, null);
    }

    public static Result manual(Money price) {
        return price == null ? none(Reason.MISSING_DATA) : new Result(price, null);
    }

    /** @param yieldPercent yield desejado em %, maior que zero */
    public static Result bazin(BigDecimal annualDividendPerShare, BigDecimal yieldPercent) {
        if (annualDividendPerShare == null) return none(Reason.MISSING_DATA);
        return rounded(annualDividendPerShare.multiply(HUNDRED).divide(yieldPercent, MathContext.DECIMAL128));
    }

    public static Result graham(AssetType assetType, BigDecimal lpa, BigDecimal vpa) {
        if (assetType != AssetType.STOCK || nonPositive(lpa) || nonPositive(vpa)) return none(Reason.NOT_APPLICABLE);
        if (lpa == null || vpa == null) return none(Reason.MISSING_DATA);
        return rounded(GRAHAM.multiply(lpa).multiply(vpa).sqrt(MathContext.DECIMAL128));
    }

    public static Margin margin(Money ceiling, Money quote) {
        BigDecimal percent = ceiling.amount().subtract(quote.amount()).multiply(HUNDRED)
                .divide(quote.amount(), 2, RoundingMode.HALF_EVEN);
        int order = quote.compareTo(ceiling);
        return new Margin(percent, order < 0 ? Status.BELOW_CEILING
                : order == 0 ? Status.AT_CEILING : Status.ABOVE_CEILING);
    }

    private static boolean nonPositive(BigDecimal value) {
        return value != null && value.signum() <= 0;
    }

    /** Teto zerado, negativo ou acima do limite de Money não é um preço. */
    private static Result rounded(BigDecimal value) {
        BigDecimal price = value.setScale(Money.SCALE, RoundingMode.HALF_EVEN);
        return price.signum() <= 0 || price.precision() > Money.PRECISION
                ? none(Reason.NOT_APPLICABLE) : new Result(Money.brl(price), null);
    }

    private static Result none(Reason reason) {
        return new Result(null, reason);
    }
}
