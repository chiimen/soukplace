CREATE TABLE market_edition (
    id integer PRIMARY KEY,
    starts_on date NOT NULL,
    ends_on date NOT NULL,
    deadline date NOT NULL,
    CHECK (deadline <= starts_on),
    CHECK (ends_on >= starts_on)
);

CREATE TABLE stand (
    edition_id integer NOT NULL REFERENCES market_edition(id),
    code varchar(10) NOT NULL,
    area integer NOT NULL CHECK (area > 0),
    electricity boolean NOT NULL,
    PRIMARY KEY (edition_id, code)
);

INSERT INTO market_edition VALUES (1, '2027-05-22', '2027-05-23', '2027-05-15');
INSERT INTO stand VALUES
    (1,'A1',4,false), (1,'A2',4,true), (1,'A3',3,true), (1,'A4',6,false),
    (1,'B1',5,true), (1,'B2',2,true), (1,'B3',4,false), (1,'B4',5,false),
    (1,'C1',3,false), (1,'C2',2,false), (1,'C3',3,true), (1,'C4',6,false);
