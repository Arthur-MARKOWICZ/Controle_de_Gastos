package br.com.controlegastos.identity.web;

import br.com.controlegastos.identity.application.UserNoteService;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/note")
class UserNoteController {

    private final UserNoteService notes;

    UserNoteController(UserNoteService notes) {
        this.notes = notes;
    }

    @GetMapping
    NoteResponse readNote() {
        return NoteResponse.from(notes.current());
    }

    @PutMapping
    NoteResponse saveNote(@RequestBody NoteRequest request) {
        return NoteResponse.from(notes.save(request.text()));
    }

    record NoteRequest(String text) {
    }

    record NoteResponse(String text, Instant updatedAt) {
        static NoteResponse from(UserNoteService.NoteView view) {
            return new NoteResponse(view.text(), view.updatedAt());
        }
    }
}
