-- Proventos lançados à mão (ADR-0047). Não geram receita no orçamento; nunca entram em logs.
CREATE TABLE investment_income (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES user_account(id),
    ticker VARCHAR(6) NOT NULL CHECK (ticker ~ '^[A-Z]{4}[0-9]{1,2}$'),
    type VARCHAR(12) NOT NULL CHECK (type IN ('DIVIDEND', 'JCP', 'FII_INCOME', 'AMORTIZATION')),
    payment_date DATE NOT NULL,
    gross_amount NUMERIC(19, 2) NOT NULL CHECK (gross_amount > 0),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX investment_income_owner_idx ON investment_income (owner_id, payment_date);
