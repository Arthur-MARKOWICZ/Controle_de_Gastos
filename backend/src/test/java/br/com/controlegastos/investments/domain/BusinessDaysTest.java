package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Calendário de dias úteis do CDI (ADR-0039). */
class BusinessDaysTest {

    @ParameterizedTest
    @ValueSource(strings = {"2026-02-16", "2026-02-17", "2026-04-03", "2026-06-04"})
    void movableHolidaysAreNotBusinessDays(String date) {
        assertThat(BusinessDays.isBusinessDay(LocalDate.parse(date))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-01-01", "2026-04-21", "2026-05-01", "2026-09-07", "2026-10-12",
            "2026-11-02", "2026-11-15", "2026-12-25", "2026-11-20", "2024-11-20"})
    void fixedHolidaysAreNotBusinessDays(String date) {
        // 2026-11-15 é domingo; vale pela própria data fixa
        assertThat(BusinessDays.isBusinessDay(LocalDate.parse(date))).isFalse();
    }

    @Test
    void blackAwarenessDayCountsOnlyFrom2024() {
        assertThat(BusinessDays.isBusinessDay(LocalDate.parse("2023-11-20"))).isTrue();
        assertThat(BusinessDays.isBusinessDay(LocalDate.parse("2024-11-20"))).isFalse();
    }

    @Test
    void weekendsAreNotBusinessDays() {
        assertThat(BusinessDays.isBusinessDay(LocalDate.parse("2026-09-19"))).isFalse();
        assertThat(BusinessDays.isBusinessDay(LocalDate.parse("2026-09-20"))).isFalse();
        assertThat(BusinessDays.isBusinessDay(LocalDate.parse("2026-09-21"))).isTrue();
    }

    @Test
    void startDayEarnsAndEndDayDoesNot() {
        assertThat(BusinessDays.count(LocalDate.parse("2026-09-17"), LocalDate.parse("2026-09-18"))).isEqualTo(1);
        assertThat(BusinessDays.count(LocalDate.parse("2026-09-17"), LocalDate.parse("2026-09-17"))).isZero();
    }

    @Test
    void goodFridayAndWeekendEarnNothingByThemselves() {
        assertThat(BusinessDays.count(LocalDate.parse("2026-04-02"), LocalDate.parse("2026-04-06"))).isEqualTo(1);
    }

    @Test
    void matchesPublishedCdiSeriesFrom2023To2026() throws IOException {
        List<LocalDate> published = Files.readAllLines(
                        Path.of("src/test/resources/investments/cdi-business-days-2023-2026.txt")).stream()
                .filter(line -> !line.startsWith("#") && !line.isBlank())
                .map(LocalDate::parse)
                .toList();

        List<LocalDate> calendar = LocalDate.parse("2023-01-02")
                .datesUntil(LocalDate.parse("2026-12-17"))
                .filter(BusinessDays::isBusinessDay)
                .toList();

        assertThat(published).hasSize(993);
        assertThat(calendar).isEqualTo(published);
    }
}
