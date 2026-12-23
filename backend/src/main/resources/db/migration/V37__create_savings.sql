-- Poupança (ADR-0044). savings_rate é a série 195 do BCB, dado público sem titular.
-- Valores dos depósitos nunca entram em logs.
CREATE TABLE savings_rate (
    start_date DATE PRIMARY KEY,
    monthly_percent NUMERIC(9, 6) NOT NULL CHECK (monthly_percent >= 0)
);

CREATE TABLE savings_deposit (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES user_account(id),
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    deposit_date DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX savings_deposit_owner_idx ON savings_deposit (owner_id, deposit_date);
