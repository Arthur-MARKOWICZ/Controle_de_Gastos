-- CDB pós-fixado em % do CDI e série do CDI por períodos (ADR-0039).
-- cdi_rate_period é dado de referência comum, sem titular, fora da exportação e
-- da exclusão de conta. Percentual do CDI, taxa e estimado nunca entram em logs.
CREATE TABLE cdi_rate_period (
    start_date DATE PRIMARY KEY,
    daily_percent NUMERIC(9, 6) NOT NULL CHECK (daily_percent > 0)
);

-- Degraus do SGS 12 (BCB) de 2023-01-02 até 2026-12-16; o primeiro vale desde 2023-01-01.
INSERT INTO cdi_rate_period (start_date, daily_percent) VALUES
    ('2023-01-01', 0.050788),
    ('2023-08-03', 0.049037),
    ('2023-09-21', 0.047279),
    ('2023-11-03', 0.045513),
    ('2023-12-14', 0.043739),
    ('2024-02-01', 0.041957),
    ('2024-03-21', 0.040168),
    ('2024-05-09', 0.039270),
    ('2024-09-19', 0.040168),
    ('2024-11-07', 0.041957),
    ('2024-12-12', 0.045513),
    ('2025-01-30', 0.049037),
    ('2025-03-20', 0.052531),
    ('2025-05-08', 0.054266),
    ('2025-06-20', 0.055131),
    ('2026-03-19', 0.054266),
    ('2026-04-30', 0.053400),
    ('2026-06-18', 0.052531),
    ('2026-08-06', 0.051660),
    ('2026-09-17', 0.050788);

ALTER TABLE cdb_position
    ADD COLUMN indexer VARCHAR(8) NOT NULL DEFAULT 'PREFIXED' CHECK (indexer IN ('PREFIXED', 'CDI')),
    ADD COLUMN cdi_percent NUMERIC(5, 2) CHECK (cdi_percent > 0 AND cdi_percent <= 300),
    ALTER COLUMN annual_rate DROP NOT NULL;

ALTER TABLE cdb_position ADD CONSTRAINT cdb_position_indexer_coherent CHECK (
    (indexer = 'PREFIXED' AND annual_rate IS NOT NULL AND cdi_percent IS NULL)
    OR (indexer = 'CDI' AND cdi_percent IS NOT NULL AND annual_rate IS NULL)
);
