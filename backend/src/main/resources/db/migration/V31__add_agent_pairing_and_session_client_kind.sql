-- Pareamento de agentes MCP (ADR-0040) e tipo de cliente da sessão.
-- Sessões existentes seguem WEB. Só hashes de código e segredo são guardados.
ALTER TABLE auth_session
    ADD COLUMN client_kind VARCHAR(16) NOT NULL DEFAULT 'WEB',
    ADD COLUMN client_label VARCHAR(80);

CREATE INDEX auth_session_user_kind_idx ON auth_session(user_id, client_kind) WHERE revoked_at IS NULL;

CREATE TABLE agent_pairing (
    id UUID PRIMARY KEY,
    user_code_hash VARCHAR(64) NOT NULL UNIQUE,
    device_secret_hash VARCHAR(64) NOT NULL UNIQUE,
    label VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    approved_at TIMESTAMPTZ,
    approved_by UUID REFERENCES user_account(id) ON DELETE CASCADE,
    denied_at TIMESTAMPTZ,
    consumed_at TIMESTAMPTZ,
    last_polled_at TIMESTAMPTZ
);

CREATE INDEX agent_pairing_expiry_idx ON agent_pairing(expires_at);
