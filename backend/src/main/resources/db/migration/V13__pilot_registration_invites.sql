-- Only digests of high-entropy one-time codes are stored. Consumption deletes the row
-- inside the same transaction as the new account, so an unsuccessful signup rolls back.
CREATE TABLE pilot_registration_invites (
    token_digest CHAR(64) PRIMARY KEY CHECK (token_digest ~ '^[a-f0-9]{64}$'),
    email VARCHAR(320) NOT NULL CHECK (email = lower(btrim(email)) AND length(email) > 0),
    role VARCHAR(16) NOT NULL CHECK (role IN ('CUSTOMER','OWNER')),
    expires_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_pilot_registration_invites_expiry ON pilot_registration_invites (expires_at);
