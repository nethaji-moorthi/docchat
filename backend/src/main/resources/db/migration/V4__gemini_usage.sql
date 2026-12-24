-- How much of each daily allowance is used. In the database because the free server restarts often.
CREATE TABLE gemini_usage (
    day  date NOT NULL,
    kind text NOT NULL,
    used int  NOT NULL,
    PRIMARY KEY (day, kind)
);
