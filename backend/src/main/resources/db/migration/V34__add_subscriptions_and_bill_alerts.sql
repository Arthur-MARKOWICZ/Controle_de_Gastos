-- Assinaturas e contas a pagar (ADR-0043): descartes de sugestões e alertas de reajuste e vencimento.
CREATE TABLE subscription_suggestion_dismissal (
    envelope_id UUID NOT NULL REFERENCES envelope(id) ON DELETE CASCADE,
    description_key VARCHAR(140) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (envelope_id, description_key)
);

ALTER TABLE notification_preference
    ADD COLUMN price_increase BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN bill_due BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE in_app_alert
    ADD COLUMN source_id UUID,
    ADD COLUMN due_date DATE;

-- Um alerta por conta a pagar e vencimento, mesmo depois de dispensado.
CREATE UNIQUE INDEX in_app_alert_bill_due_idx ON in_app_alert(source_id, due_date) WHERE alert_type = 'BILL_DUE';

ALTER TABLE in_app_alert DROP CONSTRAINT in_app_alert_alert_type_check;
ALTER TABLE in_app_alert
    ADD CONSTRAINT in_app_alert_alert_type_check
        CHECK (alert_type IN ('NEGATIVE_BALANCE', 'SHARED_EXPENSE', 'EXPENSE_PENDING_APPROVAL',
                              'PRICE_INCREASE', 'BILL_DUE'));
