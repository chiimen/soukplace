ALTER TABLE stand_application
    ADD COLUMN rejected_at timestamptz,
    ADD CONSTRAINT stand_application_rejection_without_assignment
        CHECK (rejected_at IS NULL OR assigned_stand_code IS NULL);