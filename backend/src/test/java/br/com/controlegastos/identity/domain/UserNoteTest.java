package br.com.controlegastos.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserNoteTest {

    private static final Instant NOW = Instant.parse("2026-11-24T12:00:00Z");

    @Test
    void acceptsEmptyTextAndTheLimit() {
        UserNote note = UserNote.write(UUID.randomUUID(), "", NOW);
        assertThat(note.text()).isEmpty();

        note.replace("a".repeat(2000), NOW);
        assertThat(note.text()).hasSize(2000);
        assertThat(note.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void rejectsNullAndTooLongTextKeepingThePrevious() {
        UserNote note = UserNote.write(UUID.randomUUID(), "A", NOW);

        assertThatThrownBy(() -> note.replace(null, NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> note.replace("a".repeat(2001), NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UserNote.write(UUID.randomUUID(), "a".repeat(2001), NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(note.text()).isEqualTo("A");
    }
}
