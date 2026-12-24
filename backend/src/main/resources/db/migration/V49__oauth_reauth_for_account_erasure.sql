-- Reautenticação OAuth (step-up) para exclusão de conta (ADR-0052).
ALTER TABLE oauth_authorization_state
    ADD COLUMN purpose VARCHAR(16) NOT NULL DEFAULT 'LOGIN',
    ADD COLUMN session_id UUID;

UPDATE oauth_authorization_state
SET purpose = 'LINK'
WHERE linking_user_id IS NOT NULL;

ALTER TABLE oauth_authorization_state
    ALTER COLUMN purpose DROP DEFAULT;

ALTER TABLE oauth_authorization_state
    ADD CONSTRAINT oauth_authorization_state_purpose_ck
        CHECK (purpose IN ('LOGIN', 'LINK', 'REAUTH'));

ALTER TABLE oauth_mobile_handoff
    ADD COLUMN purpose VARCHAR(16) NOT NULL DEFAULT 'LOGIN',
    ADD COLUMN session_id UUID;

ALTER TABLE oauth_mobile_handoff
    ALTER COLUMN purpose DROP DEFAULT;

ALTER TABLE oauth_mobile_handoff
    ADD CONSTRAINT oauth_mobile_handoff_purpose_ck
        CHECK (purpose IN ('LOGIN', 'REAUTH'));

CREATE TABLE oauth_reauth_proof (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    session_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ
);

CREATE INDEX oauth_reauth_proof_expiry_idx
    ON oauth_reauth_proof(expires_at)
    WHERE consumed_at IS NULL;
