-- School events, for the school calendar (MySQL 8)
--
-- Take a backup first, then run this once, after 013 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/014_school_events.sql
--
-- Holidays stay in the holidays table. The calendar API reads both tables together.
-- Every school has the calendar, so nothing is added to modules or school_module_mapping.
--
-- Safe to run again. No existing table or value is changed.

-- end_date is the same as start_date for an event of one day. The unique key stops the same
-- event from being saved twice, and also finds the events of a school by date.

CREATE TABLE IF NOT EXISTS school_events (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    school_id   BIGINT       NOT NULL,
    heading     VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,
    start_date  DATE         NOT NULL,
    end_date    DATE         NOT NULL,
    created_by  BIGINT       NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    modified_by BIGINT       NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_school_events_school_date_heading (school_id, start_date, heading),
    CONSTRAINT fk_school_events_school FOREIGN KEY (school_id) REFERENCES schools (id),
    CONSTRAINT ck_school_events_dates CHECK (end_date >= start_date)
);

SELECT 'The school events table is ready' AS result;
