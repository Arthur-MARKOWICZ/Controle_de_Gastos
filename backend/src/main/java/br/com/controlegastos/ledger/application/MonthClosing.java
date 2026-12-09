package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.domain.EnvelopePurpose;
import br.com.controlegastos.shared.money.Money;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Payload de fechamento do mês para o titular (ADR-0036). */
public record MonthClosing(
        YearMonth month,
        boolean pending,
        Summary summary,
        List<Signal> signals,
        List<Overrun> overruns) {

    public MonthClosing {
        signals = List.copyOf(signals);
        overruns = List.copyOf(overruns);
    }

    public static MonthClosing empty(YearMonth month) {
        return new MonthClosing(month, false, Summary.zero(), List.of(), List.of());
    }

    public record Summary(Money income, Money expenses, Money applied, Money netBalance) {
        public static Summary zero() {
            return new Summary(Money.zero(), Money.zero(), Money.zero(), Money.zero());
        }
    }

    public record Signal(MonthClosingSignalKind kind, UUID envelopeId, String name, Money amount) {
    }

    public record Overrun(UUID envelopeId, String name, EnvelopePurpose purpose, Money amount) {
    }
}
