-- Verbas compartilhadas avançadas (ADR-0041): regras, perfis, consentimento de renda,
-- gastos pendentes de aprovação e recebimentos do acerto de contas.
ALTER TABLE envelope
    ADD COLUMN split_mode VARCHAR(24) NOT NULL DEFAULT 'EQUAL'
        CHECK (split_mode IN ('EQUAL', 'INCOME_PROPORTIONAL')),
    ADD COLUMN approval_threshold NUMERIC(19, 2) CHECK (approval_threshold IS NULL OR approval_threshold > 0),
    -- O proprietário não tem linha em envelope_participant: o consentimento dele fica aqui.
    ADD COLUMN owner_income_use_consent_at TIMESTAMPTZ,
    ADD COLUMN owner_income_display_consent_at TIMESTAMPTZ;

ALTER TABLE envelope_participant
    ADD COLUMN profile VARCHAR(16) NOT NULL DEFAULT 'MEMBER' CHECK (profile IN ('MEMBER', 'DEPENDENT')),
    ADD COLUMN approval_limit NUMERIC(19, 2) CHECK (approval_limit IS NULL OR approval_limit > 0),
    ADD COLUMN monthly_allowance NUMERIC(19, 2) CHECK (monthly_allowance IS NULL OR monthly_allowance > 0),
    ADD COLUMN income_use_consent_at TIMESTAMPTZ,
    ADD COLUMN income_display_consent_at TIMESTAMPTZ;

ALTER TABLE envelope_participant
    ADD CONSTRAINT envelope_participant_display_needs_use
        CHECK (income_display_consent_at IS NULL OR income_use_consent_at IS NOT NULL);

CREATE TABLE pending_expense (
    id UUID PRIMARY KEY,
    envelope_id UUID NOT NULL REFERENCES envelope(id) ON DELETE CASCADE,
    requester_id UUID NOT NULL REFERENCES user_account(id) ON DELETE RESTRICT,
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    description VARCHAR(140),
    occurred_at DATE NOT NULL,
    status VARCHAR(12) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    decided_by UUID REFERENCES user_account(id) ON DELETE RESTRICT,
    decided_at TIMESTAMPTZ,
    ledger_entry_id UUID REFERENCES ledger_entry(id),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX pending_expense_envelope_status_idx ON pending_expense(envelope_id, status);
CREATE INDEX pending_expense_requester_idx ON pending_expense(requester_id);

CREATE TABLE settlement_payment (
    id UUID PRIMARY KEY,
    envelope_id UUID NOT NULL REFERENCES envelope(id) ON DELETE CASCADE,
    payer_id UUID NOT NULL REFERENCES user_account(id) ON DELETE RESTRICT,
    receiver_id UUID NOT NULL REFERENCES user_account(id) ON DELETE RESTRICT,
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    registered_at TIMESTAMPTZ NOT NULL,
    CHECK (payer_id <> receiver_id)
);

CREATE INDEX settlement_payment_envelope_idx ON settlement_payment(envelope_id, registered_at);

ALTER TABLE in_app_alert DROP CONSTRAINT in_app_alert_alert_type_check;
ALTER TABLE in_app_alert
    ADD CONSTRAINT in_app_alert_alert_type_check
        CHECK (alert_type IN ('NEGATIVE_BALANCE', 'SHARED_EXPENSE', 'EXPENSE_PENDING_APPROVAL'));
