package br.com.controlegastos.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Anotação livre da pessoa, uma por conta; só o dono lê e grava. */
@Entity
@Table(name = "user_note")
public class UserNote {

    public static final int MAX_LENGTH = 2000;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "text", nullable = false)
    private String text;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserNote() {
    }

    private UserNote(UUID userId) {
        this.userId = Objects.requireNonNull(userId);
    }

    public static UserNote write(UUID userId, String text, Instant now) {
        UserNote note = new UserNote(userId);
        note.replace(text, now);
        return note;
    }

    public void replace(String text, Instant now) {
        // Sem o texto na mensagem: a nota não pode vazar para logs nem para o cliente.
        if (text == null || text.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("A anotação deve ter até " + MAX_LENGTH + " caracteres");
        }
        this.text = text;
        this.updatedAt = Objects.requireNonNull(now);
    }

    public String text() {
        return text;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
