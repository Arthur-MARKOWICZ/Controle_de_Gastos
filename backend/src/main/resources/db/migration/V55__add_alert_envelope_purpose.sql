-- Propósito da verba no alerta in-app, para o texto de viagem sem valor nem moeda (ADR-0056).
ALTER TABLE in_app_alert ADD COLUMN envelope_purpose VARCHAR(20);

UPDATE in_app_alert AS alert
SET envelope_purpose = envelope.purpose
FROM envelope
WHERE alert.envelope_id = envelope.id;
