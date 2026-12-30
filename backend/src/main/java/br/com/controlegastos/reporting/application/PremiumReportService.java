package br.com.controlegastos.reporting.application;

import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.identity.application.PremiumRequiredException;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.investments.application.InvestmentPositionsQuery;
import br.com.controlegastos.ledger.application.LedgerReportingQuery;
import br.com.controlegastos.ledger.application.TravelReportingQuery;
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
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Relatórios do plano pago: resumo por período e apoio à declaração de imposto de renda. */
@Service
public class PremiumReportService {

    static final String TAX_NOTICE = "Este relatório é um apoio à declaração e não substitui os informes de "
            + "rendimentos do banco, da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. "
            + "As vendas só reduzem as posições, sem apurar ganho nem imposto. Não inclui imposto retido, CNPJ das "
            + "fontes nem itens excluídos. Ações, FIIs, Fiagros e Tesouro aparecem pelo custo de compra, proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são "
            + "estimativas.";
    private static final String SHARED_NOTE = "Verbas compartilhadas incluem lançamentos de outros participantes.";
    private static final String EMPTY = "Não há registros.";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final LedgerReportingQuery ledger;
    private final TravelReportingQuery travels;
    private final IncomeQuery income;
    private final InvestmentPositionsQuery investments;
    private final AuthenticationService authentication;
    private final PremiumAccess premium;
    private final Clock clock;

    public PremiumReportService(LedgerReportingQuery ledger, TravelReportingQuery travels, IncomeQuery income,
                                InvestmentPositionsQuery investments,
                                AuthenticationService authentication, PremiumAccess premium, Clock clock) {
        this.ledger = ledger;
        this.travels = travels;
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
        List<ReportDocument.Table> tables = new ArrayList<>(List.of(
                new ReportDocument.Table("Por mês", List.of("mes", "renda_mensal_brl", "renda_extra_brl",
                        "gastos_brl", "aportes_brl", "aplicado_patrimonio_brl", "diferenca_gastos_brl"),
                        months, EMPTY),
                new ReportDocument.Table("Por mês e verba", List.of("mes", "verba", "gastos_brl",
                        "aportes_brl", "diferenca_gastos_brl"), details, EMPTY)));
        // Sem linha de total: não se somam moedas diferentes (ADR-0056).
        List<List<Object>> foreign = travels.foreignTravelTotals(range.from(), range.to()).stream()
                .map(total -> List.<Object>of(total.month().toString(), SpreadsheetText.safe(total.envelopeName()),
                        total.currency().name(), total.expenses().amount()))
                .toList();
        if (!foreign.isEmpty()) {
            tables.add(new ReportDocument.Table("Viagens em outras moedas",
                    List.of("mes", "viagem", "moeda", "gastos"), foreign, EMPTY));
        }
        return new ReportDocument(filename, format,
                "Resumo de " + DATE.format(range.from()) + " a " + DATE.format(range.to()), List.of(SHARED_NOTE), tables);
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

        var holdings = investments.cdbHoldings(previousEnd, reference);
        var proceeds = investments.proceeds(LocalDate.of(year, 1, 1), reference);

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
                                "custo_referencia_brl", "custo_ano_anterior_brl"),
                                lots(AssetType.STOCK, reference, previousEnd), EMPTY),
                        new ReportDocument.Table("FIIs (custo de compra)", List.of("ticker",
                                "custo_referencia_brl", "custo_ano_anterior_brl"),
                                lots(AssetType.FII, reference, previousEnd), EMPTY),
                        new ReportDocument.Table("Fiagros (custo de compra)", List.of("ticker",
                                "custo_referencia_brl", "custo_ano_anterior_brl"),
                                lots(AssetType.FIAGRO, reference, previousEnd), EMPTY),
                        new ReportDocument.Table("CDB", List.of("inicio", "vencimento", "principal_referencia_brl",
                                "principal_ano_anterior_brl", "rendimento_estimado_brl"),
                                cdbs(holdings, reference, previousEnd), EMPTY),
                        new ReportDocument.Table("LCI e LCA", List.of("produto", "inicio", "vencimento",
                                "principal_referencia_brl", "principal_ano_anterior_brl", "rendimento_estimado_brl",
                                "tratamento"), lciLca(holdings, reference, previousEnd), EMPTY),
                        new ReportDocument.Table("Tesouro (custo de compra)", List.of("titulo", "vencimento",
                                "data_compra", "quantidade", "custo_referencia_brl", "custo_ano_anterior_brl"),
                                treasuries(reference, previousEnd), EMPTY),
                        new ReportDocument.Table("Poupança (estimada)", List.of("data_deposito",
                                "saldo_referencia_brl", "saldo_ano_anterior_brl", "rendimento_estimado_brl"),
                                savings(reference, previousEnd), EMPTY),
                        new ReportDocument.Table("Proventos do ano (valor bruto)", List.of("data", "ticker", "tipo",
                                "valor_bruto_brl"), proceeds.stream()
                                .map(p -> List.<Object>of(DATE.format(p.paymentDate()), p.ticker(),
                                        proceedLabel(p.type()), p.grossAmount().amount()))
                                .toList(), EMPTY),
                        new ReportDocument.Table("Proventos por tipo", List.of("tipo", "total_bruto_brl"),
                                proceedsByType(proceeds), EMPTY)));
    }

    private List<List<Object>> lots(AssetType assetType, LocalDate reference, LocalDate previousEnd) {
        Map<String, Money[]> byTicker = new TreeMap<>();
        for (var holding : investments.stockHoldings(reference)) {
            if (holding.assetType() != assetType) continue;
            byTicker.computeIfAbsent(holding.ticker(), t -> new Money[] {Money.zero(), Money.zero()})[0] = holding.cost();
        }
        for (var holding : investments.stockHoldings(previousEnd)) {
            if (holding.assetType() != assetType) continue;
            byTicker.computeIfAbsent(holding.ticker(), t -> new Money[] {Money.zero(), Money.zero()})[1] = holding.cost();
        }
        return byTicker.entrySet().stream()
                .map(e -> List.<Object>of(e.getKey(), e.getValue()[0].amount(), e.getValue()[1].amount()))
                .toList();
    }

    private static List<List<Object>> cdbs(List<InvestmentPositionsQuery.CdbHolding> holdings, LocalDate reference,
                                           LocalDate previousEnd) {
        return heldInYear(holdings, reference, previousEnd)
                .filter(cdb -> cdb.product().equals("CDB"))
                .map(cdb -> fixedIncome(cdb, reference, previousEnd))
                .toList();
    }

    private static List<List<Object>> lciLca(List<InvestmentPositionsQuery.CdbHolding> holdings, LocalDate reference,
                                             LocalDate previousEnd) {
        return heldInYear(holdings, reference, previousEnd)
                .filter(cdb -> !cdb.product().equals("CDB"))
                .map(cdb -> {
                    List<Object> row = fixedIncome(cdb, reference, previousEnd);
                    row.addFirst(cdb.product());
                    row.add(cdb.taxExempt() ? "Isento" : "Tributado");
                    return row;
                })
                .toList();
    }

    /** Em carteira em algum momento do ano; no vencimento a posição já não está em aberto. */
    private static Stream<InvestmentPositionsQuery.CdbHolding> heldInYear(
            List<InvestmentPositionsQuery.CdbHolding> holdings, LocalDate reference, LocalDate previousEnd) {
        return holdings.stream()
                .filter(cdb -> !cdb.startDate().isAfter(reference) && cdb.maturityDate().isAfter(previousEnd));
    }

    private static List<Object> fixedIncome(InvestmentPositionsQuery.CdbHolding cdb, LocalDate reference,
                                            LocalDate previousEnd) {
        return new ArrayList<>(List.of(DATE.format(cdb.startDate()), DATE.format(cdb.maturityDate()),
                openPrincipal(cdb, reference).amount(), openPrincipal(cdb, previousEnd).amount(),
                cdb.estimatedAtTo().subtract(cdb.estimatedAtFrom()).amount()));
    }

    private static Money openPrincipal(InvestmentPositionsQuery.CdbHolding cdb, LocalDate date) {
        boolean open = !cdb.startDate().isAfter(date) && cdb.maturityDate().isAfter(date);
        return open ? cdb.principal() : Money.zero();
    }

    private List<List<Object>> treasuries(LocalDate reference, LocalDate previousEnd) {
        return investments.treasuryPurchases().stream()
                .filter(t -> !t.purchaseDate().isAfter(reference) && t.maturityDate().isAfter(previousEnd))
                .map(t -> List.<Object>of(treasuryLabel(t.type()), DATE.format(t.maturityDate()),
                        DATE.format(t.purchaseDate()), t.quantity(),
                        (t.maturityDate().isAfter(reference) ? t.cost() : Money.zero()).amount(),
                        (t.purchaseDate().isAfter(previousEnd) ? Money.zero() : t.cost()).amount()))
                .toList();
    }

    private List<List<Object>> savings(LocalDate reference, LocalDate previousEnd) {
        return investments.savingsHoldings(previousEnd, reference).stream()
                .filter(d -> !d.depositDate().isAfter(reference))
                .map(d -> List.<Object>of(DATE.format(d.depositDate()), d.balanceAtTo().amount(),
                        (d.depositDate().isAfter(previousEnd) ? Money.zero() : d.balanceAtFrom()).amount(),
                        d.balanceAtTo().subtract(d.balanceAtFrom()).amount()))
                .toList();
    }

    private static List<List<Object>> proceedsByType(List<InvestmentPositionsQuery.Proceed> proceeds) {
        Map<String, Money> totals = new TreeMap<>();
        for (var proceed : proceeds) totals.merge(proceedLabel(proceed.type()), proceed.grossAmount(), Money::add);
        return totals.entrySet().stream()
                .map(e -> List.<Object>of(e.getKey(), e.getValue().amount()))
                .toList();
    }

    private static String treasuryLabel(String type) {
        return switch (type) {
            case "SELIC" -> "Tesouro Selic";
            case "PREFIXED" -> "Tesouro Prefixado";
            case "IPCA" -> "Tesouro IPCA+";
            default -> throw new IllegalStateException("Título desconhecido: " + type);
        };
    }

    private static String proceedLabel(String type) {
        return switch (type) {
            case "DIVIDEND" -> "Dividendo";
            case "JCP" -> "JCP";
            case "FII_INCOME" -> "Rendimento de FII/Fiagro";
            case "AMORTIZATION" -> "Amortização";
            default -> throw new IllegalStateException("Provento desconhecido: " + type);
        };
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
