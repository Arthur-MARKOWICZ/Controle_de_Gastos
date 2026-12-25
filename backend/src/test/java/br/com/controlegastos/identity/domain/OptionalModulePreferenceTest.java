package br.com.controlegastos.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OptionalModulePreferenceTest {

    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");

    @Test
    void defaultsAreAllHidden() {
        OptionalModulePreference preference = OptionalModulePreference.defaults(UUID.randomUUID(), NOW);

        assertThat(preference.carteira()).isFalse();
        assertThat(preference.business()).isFalse();
        assertThat(preference.agents()).isFalse();
        assertThat(preference.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void replaceStoresTheThreeFlags() {
        OptionalModulePreference preference = OptionalModulePreference.defaults(UUID.randomUUID(), NOW);

        preference.replace(true, false, true, NOW.plusSeconds(5));

        assertThat(preference.carteira()).isTrue();
        assertThat(preference.business()).isFalse();
        assertThat(preference.agents()).isTrue();
        assertThat(preference.updatedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    @Test
    void rejectsMissingTimestamp() {
        OptionalModulePreference preference = OptionalModulePreference.defaults(UUID.randomUUID(), NOW);

        assertThatThrownBy(() -> preference.replace(true, true, true, null))
                .isInstanceOf(NullPointerException.class);
        assertThat(preference.carteira()).isFalse();
    }

    @Test
    void rejectsMissingUserOnCreate() {
        assertThatThrownBy(() -> OptionalModulePreference.defaults(null, NOW))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void rejectsMissingTimestampOnCreate() {
        assertThatThrownBy(() -> OptionalModulePreference.defaults(UUID.randomUUID(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void hidingKeepsTheSameRowIdentity() {
        UUID userId = UUID.randomUUID();
        OptionalModulePreference preference = OptionalModulePreference.defaults(userId, NOW);
        preference.replace(true, true, true, NOW);

        preference.replace(false, false, false, NOW.plusSeconds(1));

        assertThat(preference.carteira()).isFalse();
        assertThat(preference.business()).isFalse();
        assertThat(preference.agents()).isFalse();
    }

    @Test
    void independentFlagsCanBeCombined() {
        OptionalModulePreference preference = OptionalModulePreference.defaults(UUID.randomUUID(), NOW);

        preference.replace(false, true, false, NOW);

        assertThat(preference.carteira()).isFalse();
        assertThat(preference.business()).isTrue();
        assertThat(preference.agents()).isFalse();
    }
}
