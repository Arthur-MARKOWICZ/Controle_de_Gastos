CREATE TABLE email_verification_token (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    invalidated_at TIMESTAMPTZ
);

CREATE INDEX email_verification_token_user_active_idx
    ON email_verification_token(user_id, expires_at)
    WHERE consumed_at IS NULL AND invalidated_at IS NULL;

-- Contas criadas por login social (sem senha) com o mesmo e-mail do provedor já comprovaram a posse.
UPDATE user_account u SET email_verified_at = now(), updated_at = now()
WHERE u.email_verified_at IS NULL
  AND u.password_hash IS NULL
  AND u.status = 'ACTIVE'
  AND EXISTS (SELECT 1 FROM identity_provider_link l
              WHERE l.user_id = u.id AND lower(l.provider_email) = u.email_normalized);
