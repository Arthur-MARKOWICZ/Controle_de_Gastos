-- Classe Fiagro (ADR-0052). Meses já gravados ficam com zero.
ALTER TABLE stock_lot
    ALTER COLUMN asset_type TYPE VARCHAR(6),
    DROP CONSTRAINT stock_lot_asset_type_check,
    ADD CONSTRAINT stock_lot_asset_type_check CHECK (asset_type IN ('STOCK', 'FII', 'FIAGRO'));

ALTER TABLE portfolio_snapshot
    ADD COLUMN fiagros_cost NUMERIC(19, 2) NOT NULL DEFAULT 0,
    ADD COLUMN fiagros_current NUMERIC(19, 2) NOT NULL DEFAULT 0;
