package br.com.controlegastos.ledger.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Cobranças mensais repetidas no histórico (ADR-0043). */
public final class SubscriptionDetector {

    public static final int WINDOW_MONTHS = 6;
    private static final int MIN_MONTHS = 3;
    private static final int MAX_DAY_DISTANCE = 5;
    /** A virada do mês é contada num ciclo de 31 dias: 31 e 1 ficam a um dia. */
    private static final int DAY_CYCLE = 31;
    private static final BigDecimal MAX_VARIATION = new BigDecimal("0.20");

    public record Charge(UUID envelopeId, String description, Money amount, LocalDate date) {}

    public record Candidate(UUID envelopeId, String description, Money amount, int dayOfMonth,
                            LocalDate lastChargeDate) {}

    private record Group(UUID envelopeId, String key) {}

    private SubscriptionDetector() {
    }

    public static String descriptionKey(String description) {
        if (description == null) return "";
        return Normalizer.normalize(description, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .strip()
                .replaceAll("\\s+", " ");
    }

    public static List<Candidate> detect(List<Charge> charges, LocalDate today) {
        YearMonth current = YearMonth.from(today);
        YearMonth oldest = current.minusMonths(WINDOW_MONTHS - 1);
        Map<Group, TreeMap<YearMonth, List<Charge>>> groups = new LinkedHashMap<>();
        for (Charge charge : charges) {
            String key = descriptionKey(charge.description());
            YearMonth month = YearMonth.from(charge.date());
            if (key.isEmpty() || month.isBefore(oldest) || charge.date().isAfter(today)) continue;
            groups.computeIfAbsent(new Group(charge.envelopeId(), key), ignored -> new TreeMap<>())
                    .computeIfAbsent(month, ignored -> new ArrayList<>())
                    .add(charge);
        }
        List<Candidate> found = new ArrayList<>();
        for (TreeMap<YearMonth, List<Charge>> months : groups.values()) {
            if (months.lastKey().isBefore(current.minusMonths(1))) continue;
            List<Charge> run = run(months);
            if (run.size() < MIN_MONTHS) continue;
            Charge last = run.getFirst();
            found.add(new Candidate(last.envelopeId(), last.description().strip(), last.amount(),
                    last.date().getDayOfMonth(), last.date()));
        }
        return found;
    }

    /** Meses seguidos, do último para trás, que ainda atendem aos critérios. */
    private static List<Charge> run(TreeMap<YearMonth, List<Charge>> months) {
        List<Charge> run = new ArrayList<>();
        YearMonth month = months.lastKey();
        while (months.containsKey(month) && months.get(month).size() == 1) {
            Charge charge = months.get(month).getFirst();
            if (!run.isEmpty() && (!closeDays(charge, run) || !closeAmounts(charge.amount(), run.getLast().amount()))) {
                break;
            }
            run.add(charge);
            month = month.minusMonths(1);
        }
        return run;
    }

    private static boolean closeDays(Charge charge, List<Charge> run) {
        return run.stream().allMatch(other -> {
            int distance = Math.abs(charge.date().getDayOfMonth() - other.date().getDayOfMonth());
            return Math.min(distance, DAY_CYCLE - distance) <= MAX_DAY_DISTANCE;
        });
    }

    private static boolean closeAmounts(Money previous, Money next) {
        return next.amount().subtract(previous.amount()).abs()
                .compareTo(previous.amount().multiply(MAX_VARIATION)) <= 0;
    }
}
