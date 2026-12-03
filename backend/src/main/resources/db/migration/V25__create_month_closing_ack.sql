-- Acknowledgement do ritual de fechamento do mês (ADR-0036).
-- Sem valores monetários; exclusão com a conta (ON DELETE CASCADE).
CREATE TABLE month_closing_ack (
    owner_id UUID NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    month CHAR(7) NOT NULL,
    seen_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (owner_id, month)
);
