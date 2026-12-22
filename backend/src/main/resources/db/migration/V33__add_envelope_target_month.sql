-- Prazo opcional da meta de acumulação (ADR-0042). Expand-only: coluna anulável.
ALTER TABLE envelope ADD COLUMN target_month DATE;
ALTER TABLE envelope ADD CONSTRAINT envelope_target_month_check
    CHECK (target_month IS NULL OR (purpose = 'SAVINGS_TARGET' AND EXTRACT(DAY FROM target_month) = 1));
