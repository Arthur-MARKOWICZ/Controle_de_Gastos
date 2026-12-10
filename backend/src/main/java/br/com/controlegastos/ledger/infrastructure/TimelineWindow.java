package br.com.controlegastos.ledger.infrastructure;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Período e posição do cursor dos eventos de sistema do feed, já em instantes. Evento de sistema tem
 * {@code occurredAt} = dia do instante, então "depois do cursor" na ordem do feed é: dia anterior ao
 * do cursor, ou mesmo dia e (instante, id) anteriores. Sentinelas no lugar de nulos para o PostgreSQL tipar os parâmetros.
 */
public record TimelineWindow(Instant from, Instant to, boolean filterText, String pattern, boolean hasAfter,
                             Instant dayStart, Instant dayEnd, Instant afterCreatedAt, UUID afterId, int limit) {

    public static TimelineWindow of(LocalDate from, LocalDate to, ZoneId zone, String pattern, LocalDate afterDate,
                                    Instant afterCreatedAt, UUID afterId, int limit) {
        boolean hasAfter = afterDate != null;
        return new TimelineWindow(from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant(),
                pattern != null, pattern != null ? pattern : "", hasAfter,
                hasAfter ? afterDate.atStartOfDay(zone).toInstant() : Instant.EPOCH,
                hasAfter ? afterDate.plusDays(1).atStartOfDay(zone).toInstant() : Instant.EPOCH,
                hasAfter ? afterCreatedAt : Instant.EPOCH, hasAfter ? afterId : new UUID(0, 0), limit);
    }
}
