-- Permissão, por agente, de escrever sem confirmação em apps que não perguntam (ADR-0046).
ALTER TABLE auth_session
    ADD COLUMN unconfirmed_writes BOOLEAN NOT NULL DEFAULT FALSE;
