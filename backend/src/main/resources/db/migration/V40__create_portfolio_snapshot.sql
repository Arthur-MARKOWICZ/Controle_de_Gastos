-- Histórico mensal da carteira (ADR-0044): a última gravação do mês vale.
CREATE TABLE portfolio_snapshot (
    owner_id UUID NOT NULL REFERENCES user_account(id),
    month DATE NOT NULL,
    complete BOOLEAN NOT NULL,
    fixed_income_cost NUMERIC(19, 2) NOT NULL,
    fixed_income_current NUMERIC(19, 2) NOT NULL,
    treasury_cost NUMERIC(19, 2) NOT NULL,
    treasury_current NUMERIC(19, 2) NOT NULL,
    savings_cost NUMERIC(19, 2) NOT NULL,
    savings_current NUMERIC(19, 2) NOT NULL,
    stocks_cost NUMERIC(19, 2) NOT NULL,
    stocks_current NUMERIC(19, 2) NOT NULL,
    fiis_cost NUMERIC(19, 2) NOT NULL,
    fiis_current NUMERIC(19, 2) NOT NULL,
    PRIMARY KEY (owner_id, month)
);
