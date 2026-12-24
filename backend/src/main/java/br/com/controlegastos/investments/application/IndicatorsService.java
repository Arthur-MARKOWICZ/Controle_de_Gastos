package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.PriceCeiling;
import br.com.controlegastos.investments.infrastructure.AssetFundamentalsRepository;
import br.com.controlegastos.investments.infrastructure.PriceCeilingRepository;
import br.com.controlegastos.investments.domain.PriceCeiling.Asset;
import br.com.controlegastos.investments.domain.PriceCeiling.Setting;
import br.com.controlegastos.investments.infrastructure.StockQuoteRepository;
import br.com.controlegastos.investments.domain.StockQuote;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fundamentos e preço-teto dos ativos em carteira (ADR-0054). Tudo aqui exige premium. */
@Service
public class IndicatorsService {

    private static final Setting DEFAULT_SETTING = new Setting(null, new BigDecimal("6.00"));

    private final PortfolioSummaryService portfolio;
    private final AssetFundamentalsRepository fundamentals;
    private final PriceCeilingRepository preferences;
    private final StockQuoteRepository quotes;
    private final AuthenticationService authentication;
    private final NetAccess access;

    public IndicatorsService(PortfolioSummaryService portfolio, AssetFundamentalsRepository fundamentals,
                             PriceCeilingRepository preferences, StockQuoteRepository quotes,
                             AuthenticationService authentication, NetAccess access) {
        this.portfolio = portfolio;
        this.fundamentals = fundamentals;
        this.preferences = preferences;
        this.quotes = quotes;
        this.authentication = authentication;
        this.access = access;
    }

    public record Ceiling(PriceCeiling.Method method, PriceCeiling.Result result, PriceCeiling.Margin margin) {
    }

    /** {@code fundamentals} e {@code ceiling} são nulos sem dado do provedor e sem método escolhido. */
    public record Indicator(String ticker, Fundamentals fundamentals, BigDecimal priceToEarnings,
                            BigDecimal priceToBook, Ceiling ceiling) {
    }

    @Transactional(readOnly = true)
    public List<Indicator> list() {
        access.require();
        UUID ownerId = authentication.currentUserId();
        PortfolioSummary summary = portfolio.summarize();
        // Uma linha por ticker; com classes misturadas vale a de fundo, como na consulta de fundamentos.
        Map<String, AssetType> held = new TreeMap<>();
        summary.stocks().forEach(position -> held.put(position.ticker(), AssetType.STOCK));
        summary.fiis().forEach(position -> held.put(position.ticker(), AssetType.FII));
        summary.fiagros().forEach(position -> held.put(position.ticker(), AssetType.FIAGRO));

        List<String> tickers = List.copyOf(held.keySet());
        Map<String, Fundamentals> data = fundamentals.findAll(tickers);
        Map<String, Money> prices = quotes.findAllById(tickers).stream()
                .collect(Collectors.toMap(StockQuote::ticker, StockQuote::price));
        Map<String, Asset> assets = preferences.findAssets(ownerId);
        Setting setting = preferences.findSetting(ownerId).orElse(DEFAULT_SETTING);

        return held.entrySet().stream().map(item -> {
            Fundamentals found = data.get(item.getKey());
            Money quote = prices.get(item.getKey());
            return new Indicator(item.getKey(), found,
                    multiple(quote, found == null ? null : found.lpa()),
                    multiple(quote, found == null ? null : found.vpa()),
                    ceiling(item.getValue(), setting, assets.getOrDefault(item.getKey(), Asset.NONE), found, quote));
        }).toList();
    }

    @Transactional(readOnly = true)
    public Setting setting() {
        access.require();
        return preferences.findSetting(authentication.currentUserId()).orElse(DEFAULT_SETTING);
    }

    @Transactional
    public void save(Setting setting) {
        access.require();
        preferences.save(authentication.currentUserId(), setting);
    }

    @Transactional
    public void save(String ticker, Asset asset) {
        access.require();
        preferences.save(authentication.currentUserId(), ticker, asset);
    }

    private static BigDecimal multiple(Money quote, BigDecimal perShare) {
        if (quote == null || perShare == null || perShare.signum() <= 0) return null;
        return quote.amount().divide(perShare, 2, RoundingMode.HALF_EVEN);
    }

    /** O ajuste do ticker vence o padrão, e o valor digitado vence o do provedor. */
    private static Ceiling ceiling(AssetType type, Setting setting, Asset asset, Fundamentals found, Money quote) {
        PriceCeiling.Method method = first(asset.method(), setting.defaultMethod());
        if (method == null) return null;
        PriceCeiling.Result result = switch (method) {
            case MANUAL -> PriceCeiling.manual(asset.manualPrice());
            case BAZIN -> PriceCeiling.bazin(
                    asset.annualDividendPerShare() != null
                            ? asset.annualDividendPerShare().amount() : providerDividend(found),
                    first(asset.bazinYield(), setting.bazinYield()));
            case GRAHAM -> PriceCeiling.graham(type,
                    first(asset.lpa(), value(found, Fundamentals::lpa)),
                    first(asset.vpa(), value(found, Fundamentals::vpa)));
        };
        PriceCeiling.Margin margin = result.price() == null || quote == null
                ? null : PriceCeiling.margin(result.price(), quote);
        return new Ceiling(method, result, margin);
    }

    /** DY 12m × preço de referência: o DY do provedor é calculado sobre esse preço. */
    private static BigDecimal providerDividend(Fundamentals found) {
        if (found == null || found.dividendYield() == null || found.referencePrice() == null) return null;
        return found.dividendYield().multiply(found.referencePrice()).movePointLeft(2);
    }

    private static BigDecimal value(Fundamentals found, Function<Fundamentals, BigDecimal> field) {
        return found == null ? null : field.apply(found);
    }

    private static <T> T first(T preferred, T fallback) {
        return preferred != null ? preferred : fallback;
    }
}
