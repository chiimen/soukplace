ALTER TABLE user_account
    ADD COLUMN totp_enrolled_at timestamptz;
