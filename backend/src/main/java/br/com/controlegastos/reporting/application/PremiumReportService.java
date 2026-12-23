package br.com.controlegastos.reporting.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.identity.application.PremiumRequiredException;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.investments.application.InvestmentPositionsQuery;
import br.com.controlegastos.ledger.application.LedgerReportingQuery;
import br.com.controlegastos.reporting.domain.ReportRange;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Relatórios do plano pago: resumo por período e apoio à declaração de imposto de renda. */
@Service
public class PremiumReportService {

    static final String TAX_NOTICE = "Este relatório é um apoio à declaração e não substitui os informes de "
            + "rendimentos do banco, da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. "
            + "Não inclui vendas, proventos, imposto retido, CNPJ das fontes nem itens excluídos. Ações aparecem pelo "
            + "custo de compra e o rendimento de CDB é uma estimativa.";
    private static final String SHARED_NOTE = "Verbas compartilhadas incluem lançamentos de outros participantes.";
    private static final String EMPTY = "Não há registros.";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final LedgerReportingQuery ledger;
    private final IncomeQuery income;
    private final InvestmentPositionsQuery investments;
    private final AuthenticationService authentication;
    private final PremiumAccess premium;
    private final Clock clock;

    public PremiumReportService(LedgerReportingQuery ledger, IncomeQuery income, InvestmentPositionsQuery investments,
                                AuthenticationService authentication, PremiumAccess premium, Clock clock) {
        this.ledger = ledger;
        this.income = income;
        this.investments = investments;
        this.authentication = authentication;
        this.premium = premium;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReportDocument periodSummary(ReportRange range, ReportFormat format) {
        UUID user = premiumUser();
        ReportType.PERIOD_SUMMARY.require(format);
        range.requireWholeMonths();
        // antes de months(): um intervalo enorme não pode virar uma lista enorme
        if (ChronoUnit.MONTHS.between(range.from(), range.to()) >= 12) {
            throw new IllegalArgumentException("O período máximo é de 12 meses");
        }

        List<LedgerReportingQuery.ReportEnvelope> envelopes = ledger.visibleEnvelopes().stream()
                .sorted(Comparator.comparing(LedgerReportingQuery.ReportEnvelope::name))
                .toList();
        Map<YearMonth, Map<UUID, Totals>> totals = new TreeMap<>();
        for (var entry : ledger.activeEntries(range.from().minusMonths(1), range.to())) {
            totals.computeIfAbsent(YearMonth.from(entry.occurredAt()), month -> new java.util.HashMap<>())
                    .merge(entry.envelopeId(), Totals.of(entry), Totals::add);
        }

        List<List<Object>> months = new ArrayList<>();
        List<List<Object>> details = new ArrayList<>();
        for (YearMonth month : range.months()) {
            Money expenses = Money.zero();
            Money previousExpenses = Money.zero();
            Money contributions = Money.zero();
            Money applied = Money.zero();
            // só as verbas visíveis: a consulta de lançamentos também alcança verbas em que se é dependente
            for (var envelope : envelopes) {
                Totals current = totals.getOrDefault(month, Map.of()).getOrDefault(envelope.id(), Totals.ZERO);
                Totals previous = totals.getOrDefault(month.minusMonths(1), Map.of())
                        .getOrDefault(envelope.id(), Totals.ZERO);
                contributions = contributions.add(current.contributions());
                Money spent = current.expenses();
                Money spentBefore = previous.expenses();
                if (envelope.wealthAllocation()) { // ADR-0028: aplicado, não gasto
                    applied = applied.add(spent);
                    spent = Money.zero();
                    spentBefore = Money.zero();
                }
                expenses = expenses.add(spent);
                previousExpenses = previousExpenses.add(spentBefore);
                if (spent.equals(Money.zero()) && spentBefore.equals(Money.zero())
                        && current.contributions().equals(Money.zero())) continue;
                details.add(List.of(month.toString(), SpreadsheetText.safe(envelope.name()), spent.amount(),
                        current.contributions().amount(), spent.subtract(spentBefore).amount()));
            }
            Money monthly = income.findEffective(user, month).map(snapshot -> snapshot.amount()).orElse(Money.zero());
            months.add(List.of(month.toString(), monthly.amount(), income.extraTotal(user, month).amount(),
                    expenses.amount(), contributions.amount(), applied.amount(),
                    expenses.subtract(previousExpenses).amount()));
        }

        String filename = ReportType.PERIOD_SUMMARY.filenamePrefix() + "_" + range.from() + "_" + range.to()
                + "." + format.extension();
        return new ReportDocument(filename, format,
                "Resumo de " + DATE.format(range.from()) + " a " + DATE.format(range.to()), List.of(SHARED_NOTE),
                List.of(
                        new ReportDocument.Table("Por mês", List.of("mes", "renda_mensal_brl", "renda_extra_brl",
                                "gastos_brl", "aportes_brl", "aplicado_patrimonio_brl", "diferenca_gastos_brl"),
                                months, EMPTY),
                        new ReportDocument.Table("Por mês e verba", List.of("mes", "verba", "gastos_brl",
                                "aportes_brl", "diferenca_gastos_brl"), details, EMPTY)));
    }

    @Transactional(readOnly = true)
    public ReportDocument taxSupport(int year, ReportFormat format) {
        UUID user = premiumUser();
        ReportType.TAX_SUPPORT.require(format);
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (year < 2000 || year > today.getYear()) throw new IllegalArgumentException("Ano inválido");
        LocalDate previousEnd = LocalDate.of(year - 1, 12, 31);
        LocalDate reference = year == today.getYear() ? today : LocalDate.of(year, 12, 31);

        List<List<Object>> monthly = new ArrayList<>();
        Money monthlyTotal = Money.zero();
        for (YearMonth month = YearMonth.of(year, 1); !month.isAfter(YearMonth.from(reference)); month = month.plusMonths(1)) {
            var snapshot = income.findEffective(user, month);
            if (snapshot.isEmpty()) continue;
            monthly.add(List.of(month.toString(), snapshot.get().amount().amount()));
            monthlyTotal = monthlyTotal.add(snapshot.get().amount());
        }

        var extraEntries = income.extraEntries(user, LocalDate.of(year, 1, 1),
                YearMonth.from(reference).atEndOfMonth(), null, null, null, null, Integer.MAX_VALUE);
        List<List<Object>> extras = new ArrayList<>();
        Money extraTotal = Money.zero();
        for (var extra : extraEntries.reversed()) {
            extras.add(List.of(DATE.format(extra.occurredOn()), SpreadsheetText.safe(extra.description()),
                    extra.amount().amount()));
            extraTotal = extraTotal.add(extra.amount());
        }

        List<List<Object>> totals = List.of(
                List.of("Renda mensal informada no app", monthlyTotal.amount()),
                List.of("Rendas extras", extraTotal.amount()),
                List.of("Total de rendimentos", monthlyTotal.add(extraTotal).amount()));

        String filename = ReportType.TAX_SUPPORT.filenamePrefix() + "_" + year + "." + format.extension();
        return new ReportDocument(filename, format, "Apoio à declaração de imposto de renda " + year,
                List.of(TAX_NOTICE, "Data de referência: " + DATE.format(reference)
                        + ". Posição anterior em " + DATE.format(previousEnd) + "."),
                List.of(
                        new ReportDocument.Table("Totais", List.of("item", "valor_brl"), totals, EMPTY),
                        new ReportDocument.Table("Renda informada no app", List.of("mes", "renda_mensal_brl"),
                                monthly, EMPTY),
                        new ReportDocument.Table("Rendas extras", List.of("data", "descricao", "valor_brl"),
                                extras, EMPTY),
                        new ReportDocument.Table("Ações (custo de compra)", List.of("ticker",
                                "custo_referencia_brl", "custo_ano_anterior_brl"), stocks(reference, previousEnd), EMPTY),
                        new ReportDocument.Table("CDB", List.of("inicio", "vencimento", "principal_referencia_brl",
                                "principal_ano_anterior_brl", "rendimento_estimado_brl"),
                                cdbs(reference, previousEnd), EMPTY)));
    }

    private List<List<Object>> stocks(LocalDate reference, LocalDate previousEnd) {
        Map<String, Money[]> byTicker = new TreeMap<>();
        for (var purchase : investments.stockPurchases()) {
            if (purchase.purchaseDate().isAfter(reference)) continue;
            Money[] cost = byTicker.computeIfAbsent(purchase.ticker(), t -> new Money[] {Money.zero(), Money.zero()});
            cost[0] = cost[0].add(purchase.cost());
            if (!purchase.purchaseDate().isAfter(previousEnd)) cost[1] = cost[1].add(purchase.cost());
        }
        return byTicker.entrySet().stream()
                .map(e -> List.<Object>of(e.getKey(), e.getValue()[0].amount(), e.getValue()[1].amount()))
                .toList();
    }

    /** CDBs em carteira em algum momento do ano; no vencimento a posição já não está em aberto. */
    private List<List<Object>> cdbs(LocalDate reference, LocalDate previousEnd) {
        return investments.cdbHoldings(previousEnd, reference).stream()
                .filter(cdb -> !cdb.startDate().isAfter(reference) && cdb.maturityDate().isAfter(previousEnd))
                .map(cdb -> List.<Object>of(DATE.format(cdb.startDate()), DATE.format(cdb.maturityDate()),
                        openPrincipal(cdb, reference).amount(), openPrincipal(cdb, previousEnd).amount(),
                        cdb.estimatedAtTo().subtract(cdb.estimatedAtFrom()).amount()))
                .toList();
    }

    private static Money openPrincipal(InvestmentPositionsQuery.CdbHolding cdb, LocalDate date) {
        boolean open = !cdb.startDate().isAfter(date) && cdb.maturityDate().isAfter(date);
        return open ? cdb.principal() : Money.zero();
    }

    private UUID premiumUser() {
        UUID user = authentication.currentUserId();
        if (!premium.isAllowed(user)) throw new PremiumRequiredException();
        return user;
    }

    private record Totals(Money expenses, Money contributions) {

        static final Totals ZERO = new Totals(Money.zero(), Money.zero());

        static Totals of(LedgerReportingQuery.ReportEntry entry) {
            return new Totals("EXPENSE".equals(entry.kind()) ? entry.amount() : Money.zero(),
                    "CONTRIBUTION".equals(entry.kind()) ? entry.amount() : Money.zero());
        }

        Totals add(Totals other) {
            return new Totals(expenses.add(other.expenses), contributions.add(other.contributions));
        }
    }
}
