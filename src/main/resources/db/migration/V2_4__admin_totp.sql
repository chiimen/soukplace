CREATE TABLE admin_totp (
    user_id uuid PRIMARY KEY REFERENCES user_account(id) ON DELETE CASCADE,
    encrypted_secret bytea NOT NULL,
    verified_at timestamptz,
    last_used_step bigint,
    failed_attempts integer NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    locked_until timestamptz
);
