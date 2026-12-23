-- LCI e LCA reusam o cadastro de CDB (ADR-0044).
ALTER TABLE cdb_position
    ADD COLUMN product VARCHAR(3) NOT NULL DEFAULT 'CDB' CHECK (product IN ('CDB', 'LCI', 'LCA'));
