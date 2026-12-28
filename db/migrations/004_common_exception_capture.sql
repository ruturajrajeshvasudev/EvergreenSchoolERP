-- Common exception capture: one table with every unexpected exception (MySQL 8)
--
-- Run this once, after 001, 002 and 003:
--   mysql -u root -p evergreen_school < db/migrations/004_common_exception_capture.sql
--
-- Safe to run again, and safe to run after the application has started.

-- user_id is empty when nobody was logged in. It has no foreign key on purpose:
-- saving an exception must never wait for, or fail because of, the users table.

CREATE TABLE IF NOT EXISTS common_exception_capture (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    user_id        BIGINT       NULL,
    api            VARCHAR(300) NOT NULL,
    exception_name VARCHAR(255) NOT NULL,
    stack_trace    TEXT         NOT NULL,
    occurred_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_common_exception_capture_occurred_at (occurred_at)
);


-- The latest exceptions, with the user and the school:
--
--   SELECT e.id, e.occurred_at, e.api, e.exception_name, u.username, u.school_id
--   FROM common_exception_capture e
--   LEFT JOIN users u ON u.id = e.user_id
--   ORDER BY e.occurred_at DESC
--   LIMIT 50;
--
-- The full stack trace of one of them:
--
--   SELECT stack_trace FROM common_exception_capture WHERE id = 1;
--
-- Nothing is deleted automatically. To remove old ones by hand:
--
--   DELETE FROM common_exception_capture
--   WHERE occurred_at < CURRENT_TIMESTAMP - INTERVAL 90 DAY;
