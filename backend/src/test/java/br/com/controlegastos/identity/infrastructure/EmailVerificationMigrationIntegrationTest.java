package br.com.controlegastos.identity.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Para antes da V52, insere contas antigas e migra até o fim.
@SpringBootTest(properties = {"spring.flyway.target=51?", "spring.jpa.hibernate.ddl-auto=none",
        "spring.modulith.events.republish-outstanding-events-on-restart=false"})
@Testcontainers
class EmailVerificationMigrationIntegrationTest {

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
    @DisplayName("só contas sem senha com o mesmo e-mail do provedor passam a verificadas")
    void marcaContasSociaisExistentes() {
        UUID social = conta("social@example.com", null, null, "social@example.com");
        UUID otherEmail = conta("outro@example.com", null, null, "provedor@example.com");
        UUID withPassword = conta("senha@example.com", "hash", null, "senha@example.com");
        Instant before = Instant.now().minus(10, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        UUID alreadyVerified = conta("antiga@example.com", null, before, "antiga@example.com");

        Flyway.configure().dataSource(dataSource).load().migrate();

        assertThat(verifiedAt(social)).isNotNull();
        assertThat(verifiedAt(otherEmail)).isNull();
        assertThat(verifiedAt(withPassword)).isNull();
        assertThat(verifiedAt(alreadyVerified).toInstant()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_verification_token", Long.class)).isZero();
    }

    private UUID conta(String email, String passwordHash, Instant verifiedAt, String providerEmail) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("INSERT INTO user_account (id, email_normalized, email_verified_at, status, created_at, "
                        + "updated_at, password_hash, password_changed_at) VALUES (?, ?, ?, 'ACTIVE', ?, ?, ?, ?)",
                id, email, verifiedAt == null ? null : Timestamp.from(verifiedAt), now, now,
                passwordHash, passwordHash == null ? null : now);
        jdbc.update("INSERT INTO identity_provider_link (id, user_id, provider, provider_user_id, provider_email, "
                        + "linked_at) VALUES (?, ?, 'GOOGLE', ?, ?, ?)",
                UUID.randomUUID(), id, id.toString(), providerEmail, now);
        return id;
    }

    private Timestamp verifiedAt(UUID id) {
        return jdbc.queryForObject("SELECT email_verified_at FROM user_account WHERE id = ?", Timestamp.class, id);
    }
}
