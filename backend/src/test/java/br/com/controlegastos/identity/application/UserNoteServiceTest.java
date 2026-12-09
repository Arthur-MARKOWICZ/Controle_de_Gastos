package br.com.controlegastos.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.identity.domain.UserNote;
import br.com.controlegastos.identity.infrastructure.UserNoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserNoteServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final UserNoteRepository notes = mock(UserNoteRepository.class);
    private final AuthenticationService authentication = mock(AuthenticationService.class);
    private final UUID userId = UUID.randomUUID();
    private final UserNoteService service = new UserNoteService(notes, authentication, CLOCK);

    UserNoteServiceTest() {
        when(authentication.currentUserId()).thenReturn(userId);
        when(notes.save(any(UserNote.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void missingNoteReadsAsEmptyWithoutCreatingARow() {
        when(notes.findById(userId)).thenReturn(Optional.empty());

        UserNoteService.NoteView view = service.current();

        assertThat(view.text()).isEmpty();
        assertThat(view.updatedAt()).isNull();
        verify(notes, never()).save(any());
    }

    @Test
    void firstSaveCreatesAndSecondReplaces() {
        when(notes.findById(userId)).thenReturn(Optional.empty());
        assertThat(service.save("A").text()).isEqualTo("A");

        UserNote existing = UserNote.write(userId, "A", NOW);
        when(notes.findById(userId)).thenReturn(Optional.of(existing));
        UserNoteService.NoteView view = service.save("B");

        assertThat(view.text()).isEqualTo("B");
        assertThat(view.updatedAt()).isEqualTo(NOW);
        assertThat(service.save("").text()).isEmpty();
    }

    @Test
    void invalidTextIsRejectedAndKeepsThePreviousNote() {
        UserNote existing = UserNote.write(userId, "A", NOW);
        when(notes.findById(userId)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.save("a".repeat(2001))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.save(null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(existing.text()).isEqualTo("A");
    }
}
