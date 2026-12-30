-- Divisão de renda salva por pessoa (ADR-0057). Sem vínculo com envelope.
CREATE TABLE budget_split (
    owner_id UUID PRIMARY KEY REFERENCES user_account(id) ON DELETE CASCADE,
    template VARCHAR(24) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE budget_split_part (
    owner_id UUID NOT NULL REFERENCES budget_split(owner_id) ON DELETE CASCADE,
    position INT NOT NULL,
    name VARCHAR(80) NOT NULL,
    purpose VARCHAR(20) NOT NULL,
    wealth_allocation BOOLEAN NOT NULL,
    percentage INT NOT NULL CHECK (percentage BETWEEN 1 AND 100),
    PRIMARY KEY (owner_id, position)
);
