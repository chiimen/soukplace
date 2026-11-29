CREATE TABLE user_account (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL,
    password_hash text NOT NULL,
    email_verified_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT user_account_email_normalized
        CHECK (email = lower(btrim(email))),
    CONSTRAINT user_account_email_unique UNIQUE (email)
);
