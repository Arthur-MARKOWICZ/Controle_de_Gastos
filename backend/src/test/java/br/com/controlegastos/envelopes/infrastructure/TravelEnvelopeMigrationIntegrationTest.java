package br.com.controlegastos.envelopes.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Para antes da V54, insere uma verba antiga e migra até o fim.
@SpringBootTest(properties = {"spring.flyway.target=53?", "spring.jpa.hibernate.ddl-auto=none",
        "spring.modulith.events.republish-outstanding-events-on-restart=false"})
@Testcontainers
class TravelEnvelopeMigrationIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;

    private final UUID owner = UUID.randomUUID();
    private final Timestamp now = Timestamp.from(Instant.now());

    @Test
    @DisplayName("V54 mantém verbas antigas em BRL e só aceita moeda, planejado e datas em viagem")
    void migraEProtegeOsCamposDaViagem() {
        jdbc.update("INSERT INTO user_account (id, email_normalized, status, created_at, updated_at, password_hash,"
                + " password_changed_at) VALUES (?, 'migracao@example.com', 'ACTIVE', ?, ?, 'hash', ?)",
                owner, now, now, now);
        UUID old = UUID.randomUUID();
        jdbc.update("INSERT INTO envelope(id, owner_id, name, purpose, base_amount, created_at, version)"
                + " VALUES (?, ?, 'Mercado', 'LIMIT', 200.00, ?, 0)", old, owner, now);

        Flyway.configure().dataSource(dataSource).load().migrate();

        assertThat(jdbc.queryForMap("SELECT currency, planned_amount, start_date, end_date FROM envelope WHERE id = ?", old))
                .containsEntry("currency", "BRL")
                .containsEntry("planned_amount", null)
                .containsEntry("start_date", null)
                .containsEntry("end_date", null);

        insert("TRAVEL", "'EUR'", "1500.00", "'2027-01-20'", "'2027-02-05'");
        insert("TRAVEL", "'BRL'", "NULL", "NULL", "NULL");
        refused("LIMIT", "'EUR'", "NULL", "NULL", "NULL");
        refused("LIMIT", "'BRL'", "100.00", "NULL", "NULL");
        refused("LIMIT", "'BRL'", "NULL", "'2027-01-20'", "NULL");
        refused("LIMIT", "'BRL'", "NULL", "NULL", "'2027-02-05'");
        refused("TRAVEL", "'JPY'", "NULL", "NULL", "NULL");
        refused("TRAVEL", "NULL", "NULL", "NULL", "NULL");
    }

    private void insert(String purpose, String currency, String planned, String start, String end) {
        jdbc.update("INSERT INTO envelope(id, owner_id, name, purpose, base_amount, created_at, version, currency,"
                + " planned_amount, start_date, end_date) VALUES (?, ?, 'Nova', '" + purpose + "', 0, ?, 0, "
                + currency + ", " + planned + ", " + start + ", " + end + ")", UUID.randomUUID(), owner, now);
    }

    private void refused(String purpose, String currency, String planned, String start, String end) {
        assertThatThrownBy(() -> insert(purpose, currency, planned, start, end))
                .as("%s %s %s %s %s", purpose, currency, planned, start, end)
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
