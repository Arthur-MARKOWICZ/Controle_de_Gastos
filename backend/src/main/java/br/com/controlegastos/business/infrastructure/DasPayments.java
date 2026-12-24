package br.com.controlegastos.business.infrastructure;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Competências do DAS marcadas como pagas; a existência da linha é o "pago". */
@Repository
public class DasPayments {

    private final JdbcTemplate jdbc;

    DasPayments(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Set<YearMonth> paid(UUID ownerId) {
        return jdbc.queryForList("SELECT competence FROM das_payment WHERE owner_id = ?", Date.class, ownerId)
                .stream().map(date -> YearMonth.from(date.toLocalDate())).collect(Collectors.toSet());
    }

    public void mark(UUID ownerId, YearMonth competence, Instant now) {
        jdbc.update("""
                INSERT INTO das_payment (owner_id, competence, paid_at) VALUES (?, ?, ?)
                ON CONFLICT (owner_id, competence) DO NOTHING
                """, ownerId, Date.valueOf(competence.atDay(1)), Timestamp.from(now));
    }

    public void unmark(UUID ownerId, YearMonth competence) {
        jdbc.update("DELETE FROM das_payment WHERE owner_id = ? AND competence = ?",
                ownerId, Date.valueOf(competence.atDay(1)));
    }
}
