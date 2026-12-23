-- Tesouro Direto (ADR-0047). treasury_price guarda só o último preço de resgate de cada
-- título (dado público) e é o catálogo do cadastro. Posições nunca entram em logs.
CREATE TABLE treasury_price (
    type VARCHAR(8) NOT NULL CHECK (type IN ('PREFIXED', 'SELIC', 'IPCA')),
    maturity_date DATE NOT NULL,
    price_date DATE NOT NULL,
    sell_price NUMERIC(19, 2) NOT NULL CHECK (sell_price > 0),
    PRIMARY KEY (type, maturity_date)
);

CREATE TABLE treasury_position (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES user_account(id),
    type VARCHAR(8) NOT NULL CHECK (type IN ('PREFIXED', 'SELIC', 'IPCA')),
    maturity_date DATE NOT NULL,
    quantity NUMERIC(19, 2) NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(19, 2) NOT NULL CHECK (unit_price > 0),
    purchase_date DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX treasury_position_owner_idx ON treasury_position (owner_id, purchase_date);
