ALTER TABLE users
    ADD COLUMN password_hash VARCHAR(255),
    ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'CUSTOMER',
    ADD CONSTRAINT ck_users_role CHECK (role IN ('CUSTOMER', 'OWNER', 'ADMIN'));

COMMENT ON COLUMN users.password_hash IS
    'Nullable only for pre-authentication rows created before V2; new registrations always set a BCrypt hash.';
