ALTER TABLE user_account
    ADD COLUMN session_version bigint NOT NULL DEFAULT 0;

CREATE TABLE password_reset_token (
    token_hash bytea PRIMARY KEY CHECK (octet_length(token_hash) = 32),
    user_id uuid NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    expires_at timestamptz NOT NULL,
    used_at timestamptz
);

CREATE INDEX password_reset_token_user_id_idx
    ON password_reset_token (user_id);
