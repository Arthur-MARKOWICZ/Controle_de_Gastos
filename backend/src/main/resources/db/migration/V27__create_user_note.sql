-- Anotação livre da home, uma por conta. Sem linha significa nota vazia.
CREATE TABLE user_note (
    user_id UUID PRIMARY KEY REFERENCES user_account(id) ON DELETE CASCADE,
    text TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT user_note_text_length_ck CHECK (char_length(text) <= 2000)
);
