package br.com.controlegastos.identity.application;

import br.com.controlegastos.identity.domain.UserNote;
import br.com.controlegastos.identity.infrastructure.UserNoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nota pessoal da conta autenticada; sem linha significa nota vazia. */
@Service
public class UserNoteService {

    private final UserNoteRepository notes;
    private final AuthenticationService authentication;
    private final Clock clock;

    public UserNoteService(UserNoteRepository notes, AuthenticationService authentication, Clock clock) {
        this.notes = notes;
        this.authentication = authentication;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public NoteView current() {
        return notes.findById(authentication.currentUserId()).map(NoteView::of).orElse(new NoteView("", null));
    }

    /** Substitui a nota inteira; a última gravação vence. */
    @Transactional
    public NoteView save(String text) {
        UUID userId = authentication.currentUserId();
        Instant now = clock.instant();
        UserNote note = notes.findById(userId).orElse(null);
        if (note == null) {
            note = UserNote.write(userId, text, now);
        } else {
            note.replace(text, now);
        }
        return NoteView.of(notes.save(note));
    }

    public record NoteView(String text, Instant updatedAt) {
        static NoteView of(UserNote note) {
            return new NoteView(note.text(), note.updatedAt());
        }
    }
}
