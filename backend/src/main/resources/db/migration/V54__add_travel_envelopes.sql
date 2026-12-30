-- Verba de viagem com moeda própria (ADR-0056). Verbas existentes ficam em BRL.
ALTER TABLE envelope DROP CONSTRAINT envelope_financial_configuration_check;
ALTER TABLE envelope DROP CONSTRAINT envelope_purpose_check;

ALTER TABLE envelope
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'BRL',
    ADD COLUMN planned_amount NUMERIC(19, 2),
    ADD COLUMN start_date DATE,
    ADD COLUMN end_date DATE,
    ADD CONSTRAINT envelope_purpose_check
        CHECK (purpose IN ('LIMIT', 'GOAL', 'FIXED', 'SAVINGS_TARGET', 'ANNUAL_EXPENSE', 'TRAVEL')),
    ADD CONSTRAINT envelope_financial_configuration_check
        CHECK (
            (purpose = 'SAVINGS_TARGET' AND base_amount = 0 AND target_amount IS NOT NULL AND target_amount > 0
                AND annual_amount IS NULL AND annual_due_month IS NULL AND annual_due_day IS NULL AND annual_funding_mode IS NULL)
            OR
            (purpose = 'ANNUAL_EXPENSE' AND base_amount = 0 AND target_amount IS NULL AND target_reached_at IS NULL
                AND annual_amount > 0 AND annual_due_month BETWEEN 1 AND 12 AND annual_due_day BETWEEN 1 AND 31
                AND annual_funding_mode IN ('MONTHLY', 'ONE_TIME'))
            OR
            (purpose IN ('LIMIT', 'GOAL', 'FIXED') AND target_amount IS NULL AND target_reached_at IS NULL
                AND annual_amount IS NULL AND annual_due_month IS NULL AND annual_due_day IS NULL AND annual_funding_mode IS NULL)
            OR
            (purpose = 'TRAVEL' AND base_amount = 0 AND target_amount IS NULL AND target_reached_at IS NULL
                AND annual_amount IS NULL AND annual_due_month IS NULL AND annual_due_day IS NULL AND annual_funding_mode IS NULL)
        ),
    ADD CONSTRAINT envelope_currency_check
        CHECK (currency IN ('BRL', 'USD', 'EUR', 'GBP', 'ARS', 'UYU', 'PEN', 'COP', 'MXN', 'BOB', 'CAD', 'AUD', 'CHF')),
    ADD CONSTRAINT envelope_travel_check
        CHECK (
            purpose = 'TRAVEL'
            OR (currency = 'BRL' AND planned_amount IS NULL AND start_date IS NULL AND end_date IS NULL)
        ),
    ADD CONSTRAINT envelope_planned_amount_check CHECK (planned_amount > 0),
    ADD CONSTRAINT envelope_travel_dates_check CHECK (end_date >= start_date);

-- A moeda fica travada também pelo gasto que já saiu da viagem.
CREATE INDEX ledger_entry_revision_previous_envelope_idx ON ledger_entry_revision (previous_envelope_id);
