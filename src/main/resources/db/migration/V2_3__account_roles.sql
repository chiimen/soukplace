ALTER TABLE user_account
    ADD COLUMN role varchar(16) NOT NULL DEFAULT 'EXPOSANT',
    ADD CONSTRAINT user_account_role_allowed
        CHECK (role IN ('EXPOSANT', 'ADMIN'));
