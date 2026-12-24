-- Vendas (ADR-0053), fundamentos e preço-teto (ADR-0054).
CREATE TABLE stock_sale (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES user_account(id),
    ticker VARCHAR(6) NOT NULL,
    quantity BIGINT NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(19, 2) NOT NULL CHECK (unit_price > 0),
    sale_date DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX stock_sale_owner_ticker ON stock_sale (owner_id, ticker);

-- Hora da foto, para omitir o rendimento de meses com lançamento gravado depois dela (ADR-0053).
ALTER TABLE portfolio_snapshot ADD COLUMN recorded_at TIMESTAMPTZ;

-- Dado global por ticker, como stock_quote. Linha só com ticker e fetched_at: o provedor não cobre o ativo.
CREATE TABLE asset_fundamentals (
    ticker VARCHAR(6) PRIMARY KEY,
    reference_date DATE,
    reference_price NUMERIC,
    lpa NUMERIC,
    vpa NUMERIC,
    dividend_yield NUMERIC,
    roe NUMERIC,
    roic NUMERIC,
    gross_margin NUMERIC,
    ebitda_margin NUMERIC,
    net_margin NUMERIC,
    net_debt_ebitda NUMERIC,
    debt_equity NUMERIC,
    ev_ebitda NUMERIC,
    vacancy NUMERIC,
    -- Nulo enquanto nenhuma consulta teve resposta; attempted_at guarda a última falha de rede ou 5xx.
    fetched_at TIMESTAMPTZ,
    attempted_at TIMESTAMPTZ
);

CREATE TABLE price_ceiling_setting (
    owner_id UUID PRIMARY KEY REFERENCES user_account(id),
    default_method VARCHAR(6) CHECK (default_method IN ('MANUAL', 'BAZIN', 'GRAHAM')),
    bazin_yield NUMERIC(5, 2) NOT NULL CHECK (bazin_yield > 0)
);

CREATE TABLE price_ceiling_asset (
    owner_id UUID NOT NULL REFERENCES user_account(id),
    ticker VARCHAR(6) NOT NULL,
    method VARCHAR(6) CHECK (method IN ('MANUAL', 'BAZIN', 'GRAHAM')),
    manual_price NUMERIC(19, 2) CHECK (manual_price > 0),
    annual_dividend_per_share NUMERIC(19, 2) CHECK (annual_dividend_per_share > 0),
    bazin_yield NUMERIC(5, 2) CHECK (bazin_yield > 0),
    lpa NUMERIC(20, 8),
    vpa NUMERIC(20, 8),
    PRIMARY KEY (owner_id, ticker)
);
