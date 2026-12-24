package br.com.controlegastos.identity.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.identity.domain.EmailAddress;
import br.com.controlegastos.identity.domain.UserAccount;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class UserAccountRepositoryIntegrationTest {

    private static final Instant REGISTERED_AT = Instant.parse("2026-08-28T12:00:00Z");
    private static final Instant UPGRADED_AT = Instant.parse("2026-12-24T18:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    UserAccountRepository users;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("upgrade condicional regrava só password_hash e updated_at quando o hash ainda é o esperado")
    void upgradesHashWhenPreviousHashAndActiveStatusMatch() {
        UserAccount user = persist("cas-ok@example.com", "$2a$legacy-hash");
        Instant changedAt = passwordChangedAt(user);

        int updated = users.upgradePasswordHashIfUnchanged(
                user.id(), "$2a$legacy-hash", "$argon2id$upgraded", UPGRADED_AT);

        assertThat(updated).isEqualTo(1);
        assertThat(storedHash(user)).isEqualTo("$argon2id$upgraded");
        assertThat(passwordChangedAt(user)).isEqualTo(changedAt);
        assertThat(statusOf(user)).isEqualTo("ACTIVE");
        assertThat(emailOf(user)).isEqualTo("cas-ok@example.com");
        assertThat(updatedAt(user)).isEqualTo(UPGRADED_AT.truncatedTo(ChronoUnit.MICROS));
    }

    @Test
    @Transactional
    @DisplayName("upgrade condicional afeta zero linhas se o hash já mudou e não sobrescreve a redefinição")
    void skipsUpgradeWhenPasswordHashAlreadyChanged() {
        UserAccount user = persist("cas-reset@example.com", "$2a$legacy-hash");
        jdbcTemplate.update(
                "UPDATE user_account SET password_hash = ? WHERE id = ?",
                "$argon2id$reset-concurrente",
                user.id());

        int updated = users.upgradePasswordHashIfUnchanged(
                user.id(), "$2a$legacy-hash", "$argon2id$upgrade-login", UPGRADED_AT);

        assertThat(updated).isZero();
        assertThat(storedHash(user)).isEqualTo("$argon2id$reset-concurrente");
        assertThat(statusOf(user)).isEqualTo("ACTIVE");
    }

    @Test
    @Transactional
    @DisplayName("upgrade condicional afeta zero linhas se a conta não está mais ACTIVE")
    void skipsUpgradeWhenAccountIsNoLongerActive() {
        UserAccount user = persist("cas-deleted@example.com", "$2a$legacy-hash");
        jdbcTemplate.update(
                "UPDATE user_account SET status = 'DELETED', email_normalized = ?, password_hash = NULL WHERE id = ?",
                "deleted-" + user.id() + "@invalid.local",
                user.id());

        int updated = users.upgradePasswordHashIfUnchanged(
                user.id(), "$2a$legacy-hash", "$argon2id$upgrade-login", UPGRADED_AT);

        assertThat(updated).isZero();
        assertThat(statusOf(user)).isEqualTo("DELETED");
        assertThat(storedHash(user)).isNull();
        assertThat(emailOf(user)).isEqualTo("deleted-" + user.id() + "@invalid.local");
    }

    @Test
    @Transactional
    @DisplayName("upgrade condicional afeta zero linhas para conta bloqueada e preserva o hash")
    void skipsUpgradeWhenAccountIsBlocked() {
        UserAccount user = persist("cas-blocked@example.com", "$2a$legacy-hash");
        jdbcTemplate.update("UPDATE user_account SET status = 'BLOCKED' WHERE id = ?", user.id());

        int updated = users.upgradePasswordHashIfUnchanged(
                user.id(), "$2a$legacy-hash", "$argon2id$upgrade-login", UPGRADED_AT);

        assertThat(updated).isZero();
        assertThat(storedHash(user)).isEqualTo("$2a$legacy-hash");
        assertThat(statusOf(user)).isEqualTo("BLOCKED");
    }

    private UserAccount persist(String email, String hash) {
        UserAccount user = UserAccount.register(EmailAddress.from(email), hash, REGISTERED_AT);
        return users.saveAndFlush(user);
    }

    private String storedHash(UserAccount user) {
        return jdbcTemplate.queryForObject(
                "SELECT password_hash FROM user_account WHERE id = ?", String.class, user.id());
    }

    private Instant passwordChangedAt(UserAccount user) {
        return jdbcTemplate.queryForObject(
                "SELECT password_changed_at FROM user_account WHERE id = ?", Instant.class, user.id());
    }

    private Instant updatedAt(UserAccount user) {
        return jdbcTemplate.queryForObject(
                "SELECT updated_at FROM user_account WHERE id = ?", Instant.class, user.id());
    }

    private String statusOf(UserAccount user) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM user_account WHERE id = ?", String.class, user.id());
    }

    private String emailOf(UserAccount user) {
        return jdbcTemplate.queryForObject(
                "SELECT email_normalized FROM user_account WHERE id = ?", String.class, user.id());
    }
}
