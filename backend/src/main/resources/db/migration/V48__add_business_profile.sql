-- Perfil de negócio, receitas, DAS, contexto PF/PJ da verba e avisos do MEI (ADR-0048).
CREATE TABLE business_profile (
    owner_id UUID PRIMARY KEY REFERENCES user_account(id) ON DELETE CASCADE,
    type VARCHAR(12) NOT NULL CHECK (type IN ('MEI', 'AUTONOMOUS')),
    opening_date DATE,
    budget_mode VARCHAR(10) NOT NULL CHECK (budget_mode IN ('SEPARATE', 'COMBINED')),
    active BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT business_profile_mei_opening_ck CHECK (type <> 'MEI' OR opening_date IS NOT NULL)
);

CREATE TABLE business_revenue (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    description VARCHAR(120) NOT NULL,
    received_on DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    removed_at TIMESTAMPTZ
);

CREATE INDEX business_revenue_owner_date_idx
    ON business_revenue (owner_id, received_on) WHERE removed_at IS NULL;

CREATE TABLE das_payment (
    owner_id UUID NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    competence DATE NOT NULL,
    paid_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (owner_id, competence)
);

ALTER TABLE envelope
    ADD COLUMN context VARCHAR(10) NOT NULL DEFAULT 'PERSONAL'
        CHECK (context IN ('PERSONAL', 'BUSINESS'));

ALTER TABLE notification_preference
    ADD COLUMN mei_limit BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN das_due BOOLEAN NOT NULL DEFAULT FALSE;

-- Alertas do negócio não têm verba. threshold é a faixa (80 ou 100) do limite do MEI.
ALTER TABLE in_app_alert
    ALTER COLUMN envelope_id DROP NOT NULL,
    ALTER COLUMN envelope_name DROP NOT NULL,
    ADD COLUMN threshold SMALLINT;

ALTER TABLE in_app_alert DROP CONSTRAINT in_app_alert_alert_type_check;
ALTER TABLE in_app_alert
    ADD CONSTRAINT in_app_alert_alert_type_check
        CHECK (alert_type IN ('NEGATIVE_BALANCE', 'SHARED_EXPENSE', 'EXPENSE_PENDING_APPROVAL',
                              'PRICE_INCREASE', 'BILL_DUE', 'MEI_LIMIT', 'DAS_DUE'));
ALTER TABLE in_app_alert
    ADD CONSTRAINT in_app_alert_envelope_ck
        CHECK (alert_type IN ('MEI_LIMIT', 'DAS_DUE') OR (envelope_id IS NOT NULL AND envelope_name IS NOT NULL));

-- Um alerta por dono, ano e faixa (due_date = 1º de janeiro) e por dono e competência (due_date = vencimento),
-- mesmo depois de dispensado.
CREATE UNIQUE INDEX in_app_alert_mei_limit_idx
    ON in_app_alert (owner_id, due_date, threshold) WHERE alert_type = 'MEI_LIMIT';
CREATE UNIQUE INDEX in_app_alert_das_due_idx
    ON in_app_alert (owner_id, due_date) WHERE alert_type = 'DAS_DUE';
