ALTER TABLE stand_application
    ADD COLUMN requested_stand_code varchar(10),
    ADD CONSTRAINT stand_application_requested_stand_fk
        FOREIGN KEY (edition_id, requested_stand_code)
        REFERENCES stand (edition_id, code);