-- Credential generations invalidate pre-rotation access tokens, including pre-V15 JWTs.
ALTER TABLE users ADD COLUMN credential_version UUID NOT NULL DEFAULT gen_random_uuid();
CREATE TABLE pilot_customer_recovery (
    customer_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    credential_version UUID NOT NULL,
    token_digest CHAR(64) NOT NULL UNIQUE CHECK (token_digest ~ '^[a-f0-9]{64}$'),
    issued_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL CHECK (expires_at > issued_at AND expires_at <= issued_at + interval '15 minutes')
);
CREATE INDEX ix_pilot_customer_recovery_expiry ON pilot_customer_recovery(expires_at);
