CREATE TABLE stand_application (
    id uuid PRIMARY KEY,
    edition_id integer NOT NULL REFERENCES market_edition(id),
    applicant_id uuid NOT NULL REFERENCES user_account(id),
    artisan_name varchar(120) NOT NULL CHECK (btrim(artisan_name) <> ''),
    activity varchar(160) NOT NULL CHECK (btrim(activity) <> ''),
    minimum_area integer NOT NULL CHECK (minimum_area > 0),
    electricity_required boolean NOT NULL DEFAULT false,
    assigned_stand_code varchar(10),
    created_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT stand_application_assigned_stand_fk
        FOREIGN KEY (edition_id, assigned_stand_code)
        REFERENCES stand (edition_id, code),

    CONSTRAINT stand_application_one_assignment_per_stand
        UNIQUE (edition_id, assigned_stand_code)
);

CREATE INDEX stand_application_applicant_idx
    ON stand_application (applicant_id, created_at DESC);
