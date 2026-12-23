package br.com.controlegastos.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Relógio que o teste avança; cada teste define o dia com {@link MutableClock#setDay}. */
@TestConfiguration(proxyBeanMethods = false)
public class MutableClockTestConfiguration {

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

    public static final class MutableClock extends Clock {
        private volatile Instant now = Instant.parse("2026-12-22T15:00:00Z");

        /** 12:00 em America/Sao_Paulo. */
        public void setDay(String isoDate) {
            now = LocalDate.parse(isoDate).atTime(15, 0).toInstant(ZoneOffset.UTC);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new Clock() {
                @Override public ZoneId getZone() { return zone; }
                @Override public Clock withZone(ZoneId other) { return MutableClock.this.withZone(other); }
                @Override public Instant instant() { return now; }
            };
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
