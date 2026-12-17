package br.com.controlegastos.investments.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Set;

/**
 * Calendário de dias úteis nacional, calculado sem consulta externa (ADR-0039):
 * segunda a sexta, menos feriados fixos, os móveis derivados da Páscoa e 20/11 desde 2024.
 */
public final class BusinessDays {

    private static final Set<MonthDay> FIXED_HOLIDAYS = Set.of(
            MonthDay.of(1, 1), MonthDay.of(4, 21), MonthDay.of(5, 1), MonthDay.of(9, 7),
            MonthDay.of(10, 12), MonthDay.of(11, 2), MonthDay.of(11, 15), MonthDay.of(12, 25));
    private static final MonthDay BLACK_AWARENESS_DAY = MonthDay.of(11, 20);
    private static final int BLACK_AWARENESS_FIRST_YEAR = 2024;

    private BusinessDays() {
    }

    public static boolean isBusinessDay(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) return false;
        MonthDay monthDay = MonthDay.from(date);
        if (FIXED_HOLIDAYS.contains(monthDay)) return false;
        if (monthDay.equals(BLACK_AWARENESS_DAY) && date.getYear() >= BLACK_AWARENESS_FIRST_YEAR) return false;
        LocalDate easter = easter(date.getYear());
        return !(date.equals(easter.minusDays(48)) || date.equals(easter.minusDays(47))
                || date.equals(easter.minusDays(2)) || date.equals(easter.plusDays(60)));
    }

    /** Dias úteis com {@code startInclusive <= D < endExclusive}. */
    public static int count(LocalDate startInclusive, LocalDate endExclusive) {
        return (int) startInclusive.datesUntil(endExclusive).filter(BusinessDays::isBusinessDay).count();
    }

    /** Algoritmo gregoriano anônimo (Meeus/Jones/Butcher). */
    private static LocalDate easter(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = (h + l - 7 * m + 114) % 31 + 1;
        return LocalDate.of(year, month, day);
    }
}
