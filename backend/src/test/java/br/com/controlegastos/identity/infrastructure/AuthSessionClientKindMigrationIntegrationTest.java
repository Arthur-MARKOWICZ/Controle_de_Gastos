package br.com.controlegastos.identity.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Para na V30 (antes de client_kind), insere uma sessão e migra até a V31.
@SpringBootTest(properties = {"spring.flyway.target=30", "spring.jpa.hibernate.ddl-auto=none",
        "spring.modulith.events.republish-outstanding-events-on-restart=false"})
@Testcontainers
class AuthSessionClientKindMigrationIntegrationTest {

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

    @Test
    void existingSessionsBecomeWebAfterMigration() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        Timestamp later = Timestamp.from(Instant.now().plusSeconds(3600));
        jdbc.update("INSERT INTO user_account (id, email_normalized, status, created_at, updated_at, "
                + "password_hash, password_changed_at) VALUES (?, ?, 'ACTIVE', ?, ?, 'hash', ?)",
                userId, "sessao-antiga@example.com", now, now, now);
        jdbc.update("INSERT INTO auth_session (id, user_id, refresh_secret_hash, created_at, last_used_at, "
                + "idle_expires_at, absolute_expires_at) VALUES (?, ?, 'h', ?, ?, ?, ?)",
                sessionId, userId, now, now, later, later);

        Flyway.configure().dataSource(dataSource).load().migrate();

        assertThat(jdbc.queryForObject("SELECT client_kind FROM auth_session WHERE id = ?", String.class, sessionId))
                .isEqualTo("WEB");
        assertThat(jdbc.queryForObject("SELECT client_label FROM auth_session WHERE id = ?", String.class, sessionId))
                .isNull();
    }
}
