-- Tipo do ativo informado pelo titular; lotes anteriores são ações (ADR-0047).
ALTER TABLE stock_lot
    ADD COLUMN asset_type VARCHAR(5) NOT NULL DEFAULT 'STOCK' CHECK (asset_type IN ('STOCK', 'FII'));
