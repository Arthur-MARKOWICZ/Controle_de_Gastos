package br.com.controlegastos.investments.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;
import org.yaml.snakeyaml.Yaml;

/** Cadência padrão das rodadas no application.yml (ADR-0035). */
class QuoteScheduleTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    @Test
    @DisplayName("rodada do fechamento: 1 por dia útil às 18h30, nenhuma no fim de semana nem em horário de pregão")
    void closeCronRunsOncePerBusinessDayAfterClose() {
        CronExpression cron = CronExpression.parse(quotesProperty("close-cron"));

        // Segunda 2026-11-23 até domingo 2026-11-29, em São Paulo.
        List<ZonedDateTime> runs = runsBetween(cron, at(2026, 11, 23, 0, 0), at(2026, 11, 30, 0, 0));

        assertThat(runs).hasSize(5)
                .allSatisfy(run -> assertThat(run.toLocalTime()).hasToString("18:30"))
                .noneMatch(run -> run.getDayOfWeek() == DayOfWeek.SATURDAY || run.getDayOfWeek() == DayOfWeek.SUNDAY);
    }

    private static List<ZonedDateTime> runsBetween(CronExpression cron, ZonedDateTime from, ZonedDateTime to) {
        List<ZonedDateTime> runs = new ArrayList<>();
        ZonedDateTime next = cron.next(from.minusSeconds(1));
        while (next != null && next.isBefore(to)) {
            runs.add(next);
            next = cron.next(next);
        }
        return runs;
    }

    private static ZonedDateTime at(int year, int month, int day, int hour, int minute) {
        return LocalDateTime.of(year, month, day, hour, minute).atZone(SAO_PAULO);
    }

    @SuppressWarnings("unchecked")
    private static String quotesProperty(String key) {
        try (InputStream in = QuoteScheduleTest.class.getResourceAsStream("/application.yml")) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> app = (Map<String, Object>) root.get("app");
            Map<String, Object> quotes = (Map<String, Object>) ((Map<String, Object>) app.get("investments")).get("quotes");
            return (String) quotes.get(key);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
