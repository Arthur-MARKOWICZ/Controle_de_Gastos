-- Rendas extras avulsas por competência (ADR-0038). Remoção lógica via deleted_at.
-- Dado financeiro: exclusão com a conta (ON DELETE CASCADE).
CREATE TABLE income_entry (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    description VARCHAR(120) NOT NULL,
    occurred_on DATE NOT NULL,
    competence DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ
);

CREATE INDEX income_entry_active_owner_competence_idx
    ON income_entry (owner_id, competence)
    WHERE deleted_at IS NULL;
